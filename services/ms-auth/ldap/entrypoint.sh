#!/bin/sh
# Builds the test directory from the same variables that the staff seed used to read, then runs slapd.
set -eu

BASE="dc=foraf,dc=local"
ROOT_PASSWORD="${LDAP_ADMIN_PASSWORD:-ci-only-ldap-admin}"
LDIF=/tmp/seed.ldif

mkdir -p /run/openldap /var/lib/openldap/openldap-data
sed "s|__ROOT_PASSWORD__|${ROOT_PASSWORD}|" /etc/openldap/slapd.conf.template > /etc/openldap/slapd.conf

cat > "$LDIF" <<LDIF_END
dn: $BASE
objectClass: top
objectClass: dcObject
objectClass: organization
o: FORAF
dc: foraf

dn: ou=Users,$BASE
objectClass: organizationalUnit
ou: Users

dn: ou=Groups,$BASE
objectClass: organizationalUnit
ou: Groups

LDIF_END

ADMINISTRATORS=""
RECEPTIONISTS=""
SPECIALISTS=""

add_user() {
  username="$1"
  password="$2"
  [ -n "$username" ] && [ -n "$password" ] || return 0
  cat >> "$LDIF" <<LDIF_END
dn: uid=$username,ou=Users,$BASE
objectClass: inetOrgPerson
objectClass: forafAccount
userAccountControl: 512
uid: $username
cn: $username
sn: $username
userPassword: $password

LDIF_END
}

add_group() {
  name="$1"
  members="$2"
  [ -n "$members" ] || return 0
  {
    printf 'dn: cn=%s,ou=Groups,%s\n' "$name" "$BASE"
    printf 'objectClass: groupOfNames\n'
    printf 'cn: %s\n' "$name"
    for username in $members; do
      printf 'member: uid=%s,ou=Users,%s\n' "$username" "$BASE"
    done
    printf '\n'
  } >> "$LDIF"
}

add_user "${LDAP_ADMIN_USERNAME:-}" "${LDAP_ADMIN_USER_PASSWORD:-}"
add_user "${LDAP_RECEPTIONIST_USERNAME:-}" "${LDAP_RECEPTIONIST_PASSWORD:-}"
add_user "${LDAP_OPHTHALMOLOGIST_USERNAME:-}" "${LDAP_OPHTHALMOLOGIST_PASSWORD:-}"
add_user "${LDAP_OPHTHALMOLOGIST_2_USERNAME:-}" "${LDAP_OPHTHALMOLOGIST_2_PASSWORD:-}"
# Read-only account that MS-Auth uses to check whether a staff account is still enabled; it belongs to no group.
add_user "${LDAP_SERVICE_USERNAME:-}" "${LDAP_SERVICE_PASSWORD:-}"

[ -n "${LDAP_ADMIN_USER_PASSWORD:-}" ] && ADMINISTRATORS="${LDAP_ADMIN_USERNAME:-}"
[ -n "${LDAP_RECEPTIONIST_PASSWORD:-}" ] && RECEPTIONISTS="${LDAP_RECEPTIONIST_USERNAME:-}"
[ -n "${LDAP_OPHTHALMOLOGIST_PASSWORD:-}" ] && SPECIALISTS="${LDAP_OPHTHALMOLOGIST_USERNAME:-}"
[ -n "${LDAP_OPHTHALMOLOGIST_2_PASSWORD:-}" ] && SPECIALISTS="$SPECIALISTS ${LDAP_OPHTHALMOLOGIST_2_USERNAME:-}"

add_group "FORAF-Administrators" "$ADMINISTRATORS"
add_group "FORAF-Receptionists" "$RECEPTIONISTS"
add_group "FORAF-Specialists" "$SPECIALISTS"

# A restart keeps the data of the container, so the directory is loaded only once. A failed load leaves nothing behind.
DATA=/var/lib/openldap/openldap-data
if [ ! -f "$DATA/data.mdb" ]; then
  slapadd -f /etc/openldap/slapd.conf -l "$LDIF" || { rm -f "$DATA"/*.mdb; exit 1; }
fi
exec slapd -f /etc/openldap/slapd.conf -h "ldap://0.0.0.0:389" -d 0
