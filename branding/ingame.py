"""The icon inside the game, from a moving icon made by icon.py. usage: ingame.py ICON.gif
Writes icon.png (what mod lists show) and icon_moving.png (its pictures one below the other, played by MovingIcon.java)."""
import os
import sys
from PIL import Image

SIZE = 128
out = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'water-and-stuff')
gif = Image.open(sys.argv[1])
strip = Image.new('RGBA', (SIZE, SIZE * gif.n_frames))
for i in range(gif.n_frames):
    gif.seek(i)
    strip.paste(gif.convert('RGBA').resize((SIZE, SIZE), Image.LANCZOS), (0, i * SIZE))
strip.crop((0, 0, SIZE, SIZE)).save(os.path.join(out, 'icon.png'), optimize=True)
strip.quantize(250, method=Image.Quantize.FASTOCTREE).save(os.path.join(out, 'icon_moving.png'), optimize=True)
