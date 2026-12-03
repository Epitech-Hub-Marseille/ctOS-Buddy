#!/bin/sh
# PBX_PASSWORD is the password of extension 6001. Set PBX_PUBLIC_ADDRESS when the telephone reaches the
# container through published ports, so that Asterisk announces an address the telephone can send to.
set -e
: "${PBX_PASSWORD:?set the password of extension 6001}"
NAT=""
if [ -n "$PBX_PUBLIC_ADDRESS" ]; then
  NAT="external_media_address=$PBX_PUBLIC_ADDRESS\\
external_signaling_address=$PBX_PUBLIC_ADDRESS\\
local_net=172.16.0.0/12"
fi
sed -e "s/@PASSWORD@/$PBX_PASSWORD/" -e "s/@NAT@/$NAT/" /etc/ctos/pjsip.conf.template > /etc/asterisk/pjsip.conf
cp /etc/ctos/extensions.conf /etc/asterisk/extensions.conf
printf '[general]\nrtpstart=10000\nrtpend=10019\n' > /etc/asterisk/rtp.conf
printf '[general]\n[logfiles]\nconsole => notice,warning,error\n' > /etc/asterisk/logger.conf
exec asterisk -f
