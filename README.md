<p align="center"><img src="page/logo.webp" alt="Water & Stuff" width="100%"></p>

<p align="center"><b>Water you want to jump into.</b><br>
Real waves, real depth, and light that bends, bounces and dances on the sea floor.<br>
A client-side Fabric mod for Minecraft Java 26.4 and 26.4.1.</p>

<p align="center"><a href="https://github.com/Teziiy/water-and-stuff/releases/latest"><b>Download the latest release</b></a></p>

<p align="center"><img src="page/before-after.webp" alt="The same bay in vanilla water and in Water & Stuff, no shader pack" width="100%"></p>
<p align="center"><img src="page/dive.webp" alt="A dive in slow motion" width="100%"></p>
<p align="center"><img src="page/light.webp" alt="Sunlight on a reef" width="49%"> <img src="page/colour.webp" alt="The colour setting" width="49%"></p>

## What it does

- Tall, foaming waves on the open sea; calm bays, rivers and ponds.
- Clear water that hides more the deeper it gets, bends what lies below and mirrors what stands above.
- Ripples and splashes from players, mobs, boats, items and rain.
- A bright underwater view with sunbeams, moving light on the sea floor, specks and bubbles.
- A settings menu with a live preview: colour, wave height and everything else.

It only changes what you see. It works on any server, never changes gameplay and never places anything in your world.

## Requirements

| | |
| :-- | :-- |
| Minecraft | Java Edition 26.4 or 26.4.1 |
| Fabric Loader | 0.20.1 or newer |
| Fabric API | the version for your Minecraft |
| Optional | Mod Menu, Sodium, Iris with a shader pack, Waves & Stuff 1.5.0 or newer |

Put the Water & Stuff jar and Fabric API in your `mods` folder and start the game.

## Settings

Open them from **Mod Menu**, or type `/water` in chat (with or without Mod Menu; it only exists on your side). There are no hotkeys.

Controls on the left, a live picture on the right. Every change shows at once in both the picture and the game, and is saved when you close the menu.

- **Colour**: ten ready-made water colours, a colour field with a rainbow bar, a box for a colour code, clarity, and how much of the biome's own colour mixes in.
- **Waves**: a switch, four heights to click (Calm, Gentle, Normal, Big), a height slider, foam and fine ripples. *Calm* gives a flat, reflective sea. The beach waves of Waves & Stuff keep rolling.
- **Mirror**: reflections, their strength, sun glints, mirrored camera.
- **Depth**: see-through water, depth colour, refraction, caustics.
- **Underwater**: the underwater view itself, its brightness, sunbeams and their strength, specks and bubbles, clarity.
- **Splashes**: live ripples, how fast they fade, splashes, edge curve.
- **Speed**: Low, Medium, High, Ultra and the GPU time overlay. These leave your colour and waves alone.

Above the picture you choose what it shows: sea, pool, under water, or your own world behind the menu. *Hold to compare* shows normal Minecraft water while you hold the mouse button. *Reset all* asks once before it puts everything back.

The preview is only a picture drawn by the graphics card with the mod's own water code. Its island, jetty and trees are never blocks in your world, and nothing is sent to the server.

## With Sodium, Iris and shader packs

All optional. Tested on Minecraft 26.4 with Sodium 0.9.4 and Iris 1.12.4. In our tests that Iris version did not start on 26.4.1, with or without this mod.

- **Shader pack on:** the water keeps this mod's own look. The pack draws the rest of the world, and the water is laid over its finished picture.
- **Prefer the pack's water?** Turn on *Shaders restyle water* at the top of the Colour tab. The pack then draws the water its own way, with your colour and sea waves in it. Reflections, foam, caustics and the underwater view are the pack's then. If a pack cannot take the waves it loads without them, and the menu says so.
- **Water & Stuff off (*New water* switch):** the pack's own water, untouched.

Limits: with Sodium the mirrored camera (Ultra) is not available and normal reflections are used. Over a shader pack, fog, clouds and light shafts that the pack paints without depth do not lie in front of the water, very faint rain is hidden where it falls in front of water, and thick see-through blocks such as ice show some of the sea bed behind them without its water.

## Together with Waves & Stuff

Install both (Waves & Stuff 1.5.0 or newer) and the beach waves become part of this mod's water: same color, reflections and soft foam. Switching off the sea waves leaves the beach waves rolling; those have their own switch in Waves & Stuff. Turn Water & Stuff off in its settings, or let a shader pack restyle the water, and Waves & Stuff draws its own waves again. Other mods can do the same through `dev.waterandstuff.api.WaterSurfaces`.

## More

- [How each effect works](HOW-IT-WORKS.md)
- [How the page and its footage were made](branding/README.md)

## Building

`./gradlew build` with Java 25. `./gradlew runClientGameTest -Pbackend=VULKAN|OPENGL -Poit=true|false -Pscene=<script>` builds
the test world and takes screenshots; see `WaterScenes.java` for the script commands.

## Credits

Idea, direction and in-game testing by Teziiy. Code, artwork and text made with Claude, an AI assistant. [MIT licensed](LICENSE). The clips are real in-game footage, graded and framed afterwards; the shader pack in them is [Complementary Reimagined](https://modrinth.com/shader/complementary-reimagined) r5.10.1 by EminGT, except in the before and after, which has none.
