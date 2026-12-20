package com.haochat.migration;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.Connection;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class ThreeRoundsIncrementalMigrationTest {
    @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @Test void migratesV38ToV41WithFailClosedDefaultsAndContinuity() throws Exception {
        PGSimpleDataSource ds=new PGSimpleDataSource();ds.setURL(postgres.getJdbcUrl());ds.setUser(postgres.getUsername());ds.setPassword(postgres.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").target("38").load().migrate();
        UUID tenant=UUID.randomUUID(),admin=UUID.randomUUID();try(Connection c=ds.getConnection()){c.createStatement().execute("INSERT INTO tenants(id,tenant_code,name,status) VALUES('"+tenant+"','three-rounds','Three Rounds','ACTIVE')");try(var s=c.prepareStatement("INSERT INTO users(id,tenant_id,username,display_name,password_hash,status,role) VALUES(?,?,'admin','Admin','hash','ACTIVE','TENANT_ADMIN')")){s.setObject(1,admin);s.setObject(2,tenant);s.executeUpdate();}c.createStatement().execute("INSERT INTO rtc_tenant_policies(tenant_id,updated_by) VALUES('"+tenant+"','"+admin+"')");c.createStatement().execute("INSERT INTO tenant_file_policies(tenant_id,updated_by) VALUES('"+tenant+"','"+admin+"')");}
        var result=Flyway.configure().dataSource(ds).locations("classpath:db/migration").target("41").load().migrate();assertThat(result.migrationsExecuted).isEqualTo(3);
        try(Connection c=ds.getConnection()){try(var s=c.prepareStatement("SELECT video_enabled,quality_telemetry_enabled,max_concurrent_video_calls FROM rtc_tenant_policies WHERE tenant_id=?")){s.setObject(1,tenant);try(var rs=s.executeQuery()){assertThat(rs.next()).isTrue();assertThat(rs.getBoolean("video_enabled")).isFalse();assertThat(rs.getBoolean("quality_telemetry_enabled")).isTrue();assertThat(rs.getInt("max_concurrent_video_calls")).isEqualTo(5);}}try(var s=c.prepareStatement("SELECT enabled,screen_share_enabled,recording_enabled FROM rtc_meeting_policies WHERE tenant_id=?")){s.setObject(1,tenant);try(var rs=s.executeQuery()){assertThat(rs.next()).isTrue();assertThat(rs.getBoolean("enabled")).isFalse();assertThat(rs.getBoolean("screen_share_enabled")).isFalse();assertThat(rs.getBoolean("recording_enabled")).isFalse();}}try(var s=c.prepareStatement("SELECT external_office_enabled,external_office_adapter FROM tenant_file_policies WHERE tenant_id=?")){s.setObject(1,tenant);try(var rs=s.executeQuery()){assertThat(rs.next()).isTrue();assertThat(rs.getBoolean("external_office_enabled")).isFalse();assertThat(rs.getString("external_office_adapter")).isEqualTo("disabled");}}}
    }
}
