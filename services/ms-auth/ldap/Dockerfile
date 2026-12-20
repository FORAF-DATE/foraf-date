# Directory used only by the local environment and the CI. It answers like the staff directory
# (users bound by distinguished name, groups with `member`) so ms-auth is tested against real LDAP.
FROM alpine:3.22

RUN apk add --no-cache openldap openldap-back-mdb openldap-clients

COPY slapd.conf /etc/openldap/slapd.conf.template
COPY foraf.schema /etc/openldap/schema/foraf.schema
COPY entrypoint.sh /entrypoint.sh
RUN chmod +x /entrypoint.sh

EXPOSE 389
ENTRYPOINT ["/entrypoint.sh"]
