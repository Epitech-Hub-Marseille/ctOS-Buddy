# A throwaway PBX for scripts/phone-test.sh, one extension and an echo service.
FROM alpine:3.20
RUN apk add --no-cache asterisk asterisk-sample-config
COPY pjsip.conf.template extensions.conf start.sh /etc/ctos/
ENTRYPOINT ["sh", "/etc/ctos/start.sh"]
