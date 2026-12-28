# The Waterline

The look of the Water & Stuff pages: everything is cut by one moving waterline. Above it things are foam-white and dry, below
it they turn to lit turquoise water, bend and wobble. The sections go down like a dive, with a depth mark on each header, and
come back up at the settings. Clips sit in glass frames that fill with water the deeper you are.

- `waterline.py` letters (strokes drawn for this mod, no font file), water, colour grading, frames
- `logo.py`, `headers.py`, `icon.py` the artwork
- `ingame.py` turns the moving icon into the one mod lists show inside the game
- `build.py` makes every picture in `page/` from raw footage: `python build.py FOOTAGE OUT [NAME ...] [--still]`
- `shots/` the scripts the footage was filmed with

Needs Python 3 with numpy, OpenCV and Pillow.

## Filming

`film NAME TICKS PICTURES_PER_TICK x y z yaw pitch | ...` in a test scene moves the camera along a smooth path and saves every
picture, however long each takes, so the result plays evenly. One tick is 1/20 second: one picture per tick is true speed at
20 pictures a second, three per tick is three times slow motion. `walk` moves an entity along a path, `sun` speeds up the day,
`sweep` slides a setting. See `Film.java`. Raw footage stays out of the repository; put each clip in `FOOTAGE/NAME/`.
