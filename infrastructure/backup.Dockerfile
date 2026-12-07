FROM postgres:17-alpine
RUN apk add --no-cache age && adduser -D backup
COPY backup.sh /usr/local/bin/dukaan-backup
RUN chmod 755 /usr/local/bin/dukaan-backup
USER backup
ENTRYPOINT ["/usr/local/bin/dukaan-backup"]
