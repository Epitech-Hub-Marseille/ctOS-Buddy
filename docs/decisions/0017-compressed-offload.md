# 0017 Compressed offload is turned off

## Symptom
All sound on the Buddy stopped, often when `speak` or a clip played over another sound. Restarting the app, the audio server or BuddyOS processes did not bring it back, only a reboot did.

## Cause
Compressed offload has the audio DSP (Snapdragon 660) decode MP3 itself. The robot's firmware sets `vendor.audio.offload.multiple.enabled=false`, one compressed stream at a time, yet two were opened together: `compress-offload-playback` (44.1 kHz, `com.omsoft.buddyaudiadaemon`) and `compress-offload-playback2` (16 kHz, apparently `speak`). Closing the second one logged `ADSP_ENOTREADY`, and the sound was lost. The DSP firmware is closed, so this is read from the logs, not from its code.

## Fix
Turn offload off, then restart the audio server and its clients:

    adb shell su 0 setprop audio.offload.disable 1
    adb shell su 0 setprop ctl.restart audioserver
    adb shell su 0 kill $(adb shell pidof com.omsoft.buddyaudiadaemon com.bfr.buddy.speech)

Android then decodes on the main processor and mixes everything into one ordinary stream. The vendor flag is left as it is.

**The property is lost at every reboot.** Run the commands again after each one. They need a userdebug image with `su`, which the app cannot use.

## Check
`adb shell getprop audio.offload.disable` prints `1`, and `adb shell dumpsys media.audio_flinger` shows no thread of type `OFFLOAD`.

## Alternatives
- Taking turns in the app (decision 0016): it cannot hold back the audio daemon.
- Setting `vendor.audio.offload.multiple.enabled=true`: not tried. It would allow what the DSP seems unable to do.

## Battery
Offload saves power by letting the main processor sleep during long playback. The Buddy keeps its screen on, so little of that applies. With offload off, `audioserver` used 3 % of one core out of eight while a stream was open. There is no measurement with offload on to compare against, and no drain measurement. The cost is expected to be negligible next to the screen and motors.

## Limits
Tried for a short while only. The lockups were intermittent.
