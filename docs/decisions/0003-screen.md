# 0003 Robot screen

## Context
The screen replaces the face. It has to follow the look of the ctOS screens of Watch Dogs, and its activity log must only appear when someone takes control from the web console.

## Decision
- Three states. Until the link is up, a connection window with host, device and key fingerprint. While idle, a profile screen: slate band, navy background, grey fields and a white ring showing the battery. It carries no red, so that red on this screen always means someone is in control. While controlled, a remote override screen naming the operator, with a terminal window holding the activity log.
- The log is kept by `ControlActivityLog` in the `link` module. It records only during a control session and is emptied when it ends, so nothing from an earlier session can reappear. Live control is written once per burst.
- Control is what the server announces in `session.controller`. The robot does not infer it from commands.
- Wordmark, emblem and launcher icon are those of the web console (`ctOS/public/brand`), rendered to PNG by `scripts/render-brand.sh`. They are not vector drawables because the wordmark relies on an SVG mask, which Android vectors cannot express.
- Sizes are written for the real panel, 1280x800 at 320 dpi (640x400 dp). The first layout assumed one pixel per dp and was drawn twice too large on the robot.

## Alternatives rejected
- Keeping a permanent activity panel: it was the request to remove it, and idle entries are noise for someone walking past.
- Filtering the log at display time: the entries would still pile up outside control sessions.

## Trade-offs
- A technician no longer sees link events on screen. The connection window shows the current state and its detail, and the server log has the history.
- The screens in `docs/screenshots/` are renders of an HTML copy of the layout, not of a device.
