FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70

RUN addgroup -g 10001 -S haochat && adduser -u 10001 -S -D -H -G haochat haochat \
    && mkdir -p /app /var/lib/haochat/files /var/lib/haochat/operations \
    && chown -R 10001:10001 /app /var/lib/haochat
WORKDIR /app
COPY --chown=10001:10001 target/haochat-server-0.1.0-SNAPSHOT.jar /app/haochat.jar
COPY --chown=10001:10001 deploy/private/app-entrypoint.sh /app/app-entrypoint.sh
RUN chmod 0555 /app/app-entrypoint.sh

USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["/app/app-entrypoint.sh"]
