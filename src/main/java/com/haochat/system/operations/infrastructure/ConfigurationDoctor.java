package com.haochat.system.operations.infrastructure;

import com.haochat.rtc.api.IceConfiguration;
import com.haochat.shared.api.DeliverySettings;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Standalone, redacted preflight check used before the Spring application starts. */
public final class ConfigurationDoctor {
    static final int READY = 0;
    static final int INVALID_CONFIGURATION = 10;
    static final int DEPENDENCY_UNREACHABLE = 20;
    static final int MIGRATION_REQUIRED = 30;
    static final int UNSAFE_STORAGE = 40;
    static final int INTERNAL_ERROR = 50;
    private static final int EXPECTED_MIGRATION = 44;

    private ConfigurationDoctor() {}

    public static void main(String[] args) {
        Result result;
        try {
            result = inspect(System.getenv());
        } catch (Exception failure) {
            result = new Result("ERROR", INTERNAL_ERROR,
                    List.of(new Check("internal", "FAIL", "DOCTOR_INTERNAL_ERROR")));
        }
        System.out.println(result.toJson());
        System.exit(result.exitCode());
    }

    static Result inspect(Map<String, String> env) {
        List<Check> checks = new ArrayList<>();
        int exit = READY;
        exit = max(exit, checkJava(checks));
        exit = max(exit, checkProductionPolicy(env, checks));
        exit = max(exit, checkPublicBoundary(env, checks));
        exit = max(exit, checkSecrets(env, checks));
        exit = max(exit, checkStorage(env, checks));
        exit = max(exit, checkDatabase(env, checks));
        exit = max(exit, checkRedis(env, checks));
        exit = max(exit, checkOptionalDependencies(env, checks));
        checks.sort(Comparator.comparing(Check::id));
        return new Result(exit == READY ? "READY" : "NOT_READY", exit, List.copyOf(checks));
    }

    private static int checkJava(List<Check> checks) {
        int feature = Runtime.version().feature();
        if (feature == 21) {
            checks.add(new Check("java", "PASS", "JAVA_21"));
            return READY;
        }
        checks.add(new Check("java", "FAIL", "JAVA_MAJOR_UNSUPPORTED"));
        return INVALID_CONFIGURATION;
    }

    private static int checkProductionPolicy(Map<String, String> env, List<Check> checks) {
        boolean production = "production".equalsIgnoreCase(value(env, "HAOCHAT_ENVIRONMENT", "development"));
        if (!production) {
            checks.add(new Check("production-policy", "PASS", "NON_PRODUCTION_MODE"));
            return READY;
        }
        boolean bootstrapEnabled = flag(env, "HAOCHAT_BOOTSTRAP_ENABLED");
        boolean unsafe = flag(env, "HAOCHAT_LOCAL_REVIEW_DEVICE_CODE_ENABLED")
                || flag(env, "HAOCHAT_LOCAL_REVIEW_VERIFICATION_CODE_ENABLED")
                || flag(env, "HAOCHAT_DEBUG")
                || (bootstrapEnabled && !secret(env, "HAOCHAT_BOOTSTRAP_TOKEN", 32))
                || (!bootstrapEnabled && !value(env, "HAOCHAT_BOOTSTRAP_TOKEN", "").isBlank());
        checks.add(new Check("production-policy", unsafe ? "FAIL" : "PASS",
                unsafe ? "PRODUCTION_REVIEW_OR_BOOTSTRAP_FORBIDDEN" : "PRODUCTION_RESTRICTIONS_ACTIVE"));
        return unsafe ? INVALID_CONFIGURATION : READY;
    }

    private static int checkPublicBoundary(Map<String, String> env, List<Check> checks) {
        try {
            URI uri = URI.create(required(env, "HAOCHAT_PUBLIC_BASE_URL"));
            int hops = Integer.parseInt(value(env, "HAOCHAT_TRUSTED_PROXY_HOPS", "0"));
            boolean production = "production".equalsIgnoreCase(value(env, "HAOCHAT_ENVIRONMENT", "development"));
            boolean valid = uri.getHost() != null && uri.getUserInfo() == null && uri.getQuery() == null
                    && uri.getFragment() == null && hops >= 0 && hops <= 5
                    && (!production || ("https".equalsIgnoreCase(uri.getScheme()) && hops > 0));
            checks.add(new Check("public-boundary", valid ? "PASS" : "FAIL",
                    valid ? "PUBLIC_BOUNDARY_VALID" : "PUBLIC_TLS_OR_PROXY_INVALID"));
            return valid ? READY : INVALID_CONFIGURATION;
        } catch (RuntimeException failure) {
            checks.add(new Check("public-boundary", "FAIL", "PUBLIC_BASE_URL_INVALID"));
            return INVALID_CONFIGURATION;
        }
    }

    private static int checkSecrets(Map<String, String> env, List<Check> checks) {
        boolean valid = secret(env, "HAOCHAT_DB_PASSWORD", 16)
                && secret(env, "HAOCHAT_REDIS_PASSWORD", 16)
                && secret(env, "HAOCHAT_METRICS_TOKEN", 32);
        if (flag(env, "HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED")) {
            valid &= secret(env, "HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY", 32);
        }
        checks.add(new Check("required-secrets", valid ? "PASS" : "FAIL",
                valid ? "REQUIRED_SECRETS_PRESENT" : "REQUIRED_SECRET_MISSING_OR_SHORT"));
        return valid ? READY : INVALID_CONFIGURATION;
    }

    private static int checkStorage(Map<String, String> env, List<Check> checks) {
        try {
            Path storage = Path.of(required(env, "HAOCHAT_FILES_STORAGE_PATH")).toAbsolutePath().normalize();
            long minimum = Long.parseLong(value(env, "HAOCHAT_MIN_FREE_BYTES", "1073741824"));
            String normalized = storage.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            boolean broad = storage.getParent() == null || normalized.endsWith("/target")
                    || normalized.contains("/app/target") || normalized.equals("/app")
                    || normalized.matches("^[a-z]:/app$");
            if (broad) {
                checks.add(new Check("file-storage", "FAIL", "STORAGE_PATH_UNSAFE"));
                return UNSAFE_STORAGE;
            }
            Files.createDirectories(storage);
            Path probe = Files.createTempFile(storage, ".haochat-doctor-", ".probe");
            Files.delete(probe);
            FileStore store = Files.getFileStore(storage);
            boolean enough = store.getUsableSpace() >= minimum;
            checks.add(new Check("file-storage", enough ? "PASS" : "FAIL",
                    enough ? "STORAGE_WRITABLE_WITH_HEADROOM" : "STORAGE_HEADROOM_LOW"));
            return enough ? READY : UNSAFE_STORAGE;
        } catch (Exception failure) {
            checks.add(new Check("file-storage", "FAIL", "STORAGE_UNAVAILABLE"));
            return UNSAFE_STORAGE;
        }
    }

    private static int checkDatabase(Map<String, String> env, List<Check> checks) {
        String url = value(env, "HAOCHAT_DB_URL", "");
        String user = value(env, "HAOCHAT_DB_USERNAME", "");
        String password = value(env, "HAOCHAT_DB_PASSWORD", "");
        if (!url.startsWith("jdbc:postgresql://") || user.isBlank()) {
            checks.add(new Check("postgresql", "FAIL", "DATABASE_CONFIGURATION_INVALID"));
            return INVALID_CONFIGURATION;
        }
        try (Connection connection = DriverManager.getConnection(url, user, password);
             Statement statement = connection.createStatement()) {
            try (ResultSet result = statement.executeQuery("SELECT 1")) {
                result.next();
            }
            int migration;
            try {
                migration = readMigration(statement);
            } catch (java.sql.SQLException unreadable) {
                checks.add(new Check("postgresql", "FAIL", "DATABASE_MIGRATION_HISTORY_UNREADABLE"));
                return MIGRATION_REQUIRED;
            }
            if (migration < 0) {
                checks.add(new Check("postgresql", "FAIL", "DATABASE_MIGRATION_HISTORY_INVALID"));
                return MIGRATION_REQUIRED;
            }
            if (migration > EXPECTED_MIGRATION) {
                checks.add(new Check("postgresql", "FAIL", "DATABASE_SCHEMA_NEWER_THAN_APPLICATION"));
                return MIGRATION_REQUIRED;
            }
            if (migration < EXPECTED_MIGRATION) {
                boolean allowed = flag(env, "HAOCHAT_DOCTOR_ALLOW_PENDING_MIGRATIONS");
                checks.add(new Check("postgresql", allowed ? "WARN" : "FAIL",
                        allowed ? "DATABASE_MIGRATION_PENDING_ALLOWED" : "DATABASE_MIGRATION_REQUIRED"));
                return allowed ? READY : MIGRATION_REQUIRED;
            }
            checks.add(new Check("postgresql", "PASS", "DATABASE_REACHABLE_SCHEMA_CURRENT"));
            return READY;
        } catch (Exception failure) {
            checks.add(new Check("postgresql", "FAIL", "DATABASE_UNREACHABLE"));
            return DEPENDENCY_UNREACHABLE;
        }
    }

    // Pending migrations are allowed only for a clean schema or a continuous, successful prefix.
    private static int readMigration(Statement statement) throws java.sql.SQLException {
        try (ResultSet result = statement.executeQuery("""
                SELECT to_regclass('flyway_schema_history') IS NOT NULL,
                       EXISTS (SELECT FROM pg_class WHERE relnamespace = current_schema()::regnamespace
                               AND relkind IN ('r','p','v','m','S','f'))
                """)) {
            if (!result.next()) return -1;
            if (!result.getBoolean(1)) return result.getBoolean(2) ? -1 : 0;
        }
        try (ResultSet result = statement.executeQuery("""
                SELECT count(*), count(DISTINCT version), min(version::integer), max(version::integer),
                       count(*) FILTER (WHERE success IS NOT TRUE OR version IS NULL OR version !~ '^[1-9][0-9]*$')
                FROM flyway_schema_history
                """)) {
            if (!result.next() || result.getInt(5) != 0) return -1;
            int count = result.getInt(1);
            if (count == 0) return -1;
            int max = result.getInt(4);
            if (max > EXPECTED_MIGRATION) return max;
            return result.getInt(3) == 1 && count == max && result.getInt(2) == count ? max : -1;
        }
    }

    private static int checkRedis(Map<String, String> env, List<Check> checks) {
        String host = value(env, "HAOCHAT_REDIS_HOST", "");
        int port;
        try {
            port = Integer.parseInt(value(env, "HAOCHAT_REDIS_PORT", "6379"));
        } catch (NumberFormatException failure) {
            checks.add(new Check("redis", "FAIL", "REDIS_CONFIGURATION_INVALID"));
            return INVALID_CONFIGURATION;
        }
        try (Socket socket = connect(host, port)) {
            String password = value(env, "HAOCHAT_REDIS_PASSWORD", "");
            if (!password.isBlank()) {
                writeResp(socket, "AUTH", password);
                if (!readLine(socket).startsWith("+OK")) throw new IOException("auth rejected");
            }
            writeResp(socket, "PING");
            if (!readLine(socket).startsWith("+PONG")) throw new IOException("ping rejected");
            checks.add(new Check("redis", "PASS", "REDIS_REACHABLE"));
            return READY;
        } catch (Exception failure) {
            checks.add(new Check("redis", "FAIL", "REDIS_UNREACHABLE"));
            return DEPENDENCY_UNREACHABLE;
        }
    }

    private static int checkOptionalDependencies(Map<String, String> env, List<Check> checks) {
        int exit = READY;
        if ("disabled".equalsIgnoreCase(value(env, "HAOCHAT_DOCUMENT_OFFICE_ADAPTER", "disabled"))) {
            checks.add(new Check("office", "PASS", "OFFICE_DISABLED"));
        } else if (!secret(env, "HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET", 32)) {
            checks.add(new Check("office", "FAIL", "OFFICE_SECRET_MISSING_OR_SHORT"));
            exit = max(exit, INVALID_CONFIGURATION);
        } else {
            checks.add(new Check("office", "FAIL", "OFFICE_ADAPTER_UNAVAILABLE"));
            exit = max(exit, INVALID_CONFIGURATION);
        }
        exit = max(exit, checkDelivery(env, checks, "device-code", "HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN",
                "HAOCHAT_DEVICE_CODE_WEBHOOK_URL"));
        exit = max(exit, checkDelivery(env, checks, "login-code", "HAOCHAT_VERIFICATION_WEBHOOK_TOKEN",
                "HAOCHAT_EMAIL_CODE_WEBHOOK_URL", "HAOCHAT_PHONE_CODE_WEBHOOK_URL"));
        String adapter = value(env, "HAOCHAT_RTC_ADAPTER", "disabled");
        if (!List.of("disabled", "webrtc").contains(adapter)
                || !"disabled".equals(value(env, "HAOCHAT_RTC_MEETING_ADAPTER", "disabled"))) {
            checks.add(new Check("rtc", "FAIL", "RTC_DEPENDENCY_INVALID"));
            exit = max(exit, INVALID_CONFIGURATION);
        } else if (flag(env, "HAOCHAT_RTC_ENABLED")) {
            boolean configured = "webrtc".equals(adapter)
                    && IceConfiguration.valid(IceConfiguration.urls(value(env, "HAOCHAT_RTC_STUN_URLS", "")),
                            IceConfiguration.urls(value(env, "HAOCHAT_RTC_TURN_URLS", "")))
                    && IceConfiguration.validLifetime(value(env, "HAOCHAT_RTC_CREDENTIAL_TTL_SECONDS", "600"))
                    && IceConfiguration.validSecret(env.get("HAOCHAT_RTC_TURN_SHARED_SECRET"))
                    && !value(env, "HAOCHAT_RTC_PREFLIGHT_HOST", "").isBlank();
            if (!configured) {
                checks.add(new Check("rtc", "FAIL", "RTC_DEPENDENCY_INVALID"));
                exit = max(exit, INVALID_CONFIGURATION);
            } else {
                exit = max(exit, declaredSocket(env, checks, "rtc", "HAOCHAT_RTC_PREFLIGHT_HOST",
                        "HAOCHAT_RTC_PREFLIGHT_PORT", 3478));
            }
        } else {
            checks.add(new Check("rtc", "PASS", "RTC_DISABLED"));
        }
        if (flag(env, "HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED")) {
            exit = max(exit, requiredHttpsEndpoint(env, checks, "webhook",
                    "HAOCHAT_OPEN_PLATFORM_WEBHOOK_PREFLIGHT_URL"));
        } else {
            checks.add(new Check("webhook", "PASS", "WEBHOOK_DISABLED"));
        }
        return exit;
    }

    private static int checkDelivery(Map<String, String> env, List<Check> checks, String id,
            String tokenKey, String... urlKeys) {
        boolean enabled = false;
        boolean valid = true;
        for (String key : urlKeys) {
            String address = value(env, key, "");
            if (address.isBlank()) continue;
            enabled = true;
            valid &= DeliverySettings.validAddress(address);
        }
        if (!enabled && value(env, tokenKey, "").isBlank()) {
            checks.add(new Check(id, "PASS", "DELIVERY_DISABLED"));
            return READY;
        }
        if (!enabled || !valid || !DeliverySettings.validToken(env.get(tokenKey))) {
            checks.add(new Check(id, "FAIL", "DELIVERY_CONFIGURATION_INVALID"));
            return INVALID_CONFIGURATION;
        }
        checks.add(new Check(id, "PASS", "DELIVERY_CONFIGURATION_VALID"));
        return READY;
    }

    private static int requiredHttpsEndpoint(Map<String, String> env, List<Check> checks, String id, String urlKey) {
        try {
            URI uri = URI.create(required(env, urlKey));
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) throw new IOException();
            int port = uri.getPort() > 0 ? uri.getPort() : 443;
            try (Socket ignored = connect(uri.getHost(), port)) {
                checks.add(new Check(id, "PASS", id.toUpperCase(Locale.ROOT) + "_REACHABLE"));
                return READY;
            }
        } catch (Exception failure) {
            checks.add(new Check(id, "FAIL", id.toUpperCase(Locale.ROOT) + "_UNREACHABLE"));
            return DEPENDENCY_UNREACHABLE;
        }
    }

    private static int declaredSocket(Map<String, String> env, List<Check> checks, String id,
            String hostKey, String portKey, int defaultPort) {
        try {
            String host = required(env, hostKey);
            int port = Integer.parseInt(value(env, portKey, Integer.toString(defaultPort)));
            try (Socket ignored = connect(host, port)) {
                checks.add(new Check(id, "PASS", id.toUpperCase(Locale.ROOT) + "_REACHABLE"));
                return READY;
            }
        } catch (Exception failure) {
            checks.add(new Check(id, "FAIL", id.toUpperCase(Locale.ROOT) + "_UNREACHABLE"));
            return DEPENDENCY_UNREACHABLE;
        }
    }

    private static Socket connect(String host, int port) throws IOException {
        if (host == null || host.isBlank() || port < 1 || port > 65535) throw new IOException();
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), 2000);
        socket.setSoTimeout(2000);
        return socket;
    }

    private static void writeResp(Socket socket, String... values) throws IOException {
        StringBuilder command = new StringBuilder("*").append(values.length).append("\r\n");
        for (String value : values) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            command.append('$').append(bytes.length).append("\r\n").append(value).append("\r\n");
        }
        socket.getOutputStream().write(command.toString().getBytes(StandardCharsets.UTF_8));
        socket.getOutputStream().flush();
    }

    private static String readLine(Socket socket) throws IOException {
        StringBuilder value = new StringBuilder();
        int current;
        while ((current = socket.getInputStream().read()) >= 0 && current != '\n') {
            if (current != '\r') value.append((char) current);
            if (value.length() > 256) throw new IOException();
        }
        return value.toString();
    }

    private static boolean flag(Map<String, String> env, String key) {
        return "true".equalsIgnoreCase(value(env, key, "false"));
    }

    private static boolean secret(Map<String, String> env, String key, int minimum) {
        String value = value(env, key, "");
        return value.length() >= minimum && !value.toLowerCase(Locale.ROOT).contains("change-me");
    }

    private static String required(Map<String, String> env, String key) {
        String value = value(env, key, "");
        if (value.isBlank()) throw new IllegalArgumentException(key);
        return value;
    }

    private static String value(Map<String, String> env, String key, String fallback) {
        String value = env.get(key);
        return value == null ? fallback : value.trim();
    }

    private static int max(int left, int right) {
        return Math.max(left, right);
    }

    record Check(String id, String status, String code) {
        String toJson() {
            return "{\"id\":\"" + escape(id) + "\",\"status\":\"" + escape(status)
                    + "\",\"code\":\"" + escape(code) + "\"}";
        }
    }

    record Result(String status, int exitCode, List<Check> checks) {
        String toJson() {
            StringBuilder json = new StringBuilder("{\"schemaVersion\":\"haochat.config-doctor.v1\"")
                    .append(",\"checkedAt\":\"").append(Instant.now()).append('\"')
                    .append(",\"status\":\"").append(status).append('\"')
                    .append(",\"exitCode\":").append(exitCode).append(",\"checks\":[");
            for (int index = 0; index < checks.size(); index++) {
                if (index > 0) json.append(',');
                json.append(checks.get(index).toJson());
            }
            return json.append("]}").toString();
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
