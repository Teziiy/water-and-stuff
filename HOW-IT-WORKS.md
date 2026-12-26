# How each effect works

- **Own water mesh.** Vanilla is stopped from building water. The mod builds its own surface per chunk section, only when that section changes. It is finely divided near you and simple far away.
- **See-through.** Once the solid world is drawn, the picture and its depth are copied. Water shows that copy.
- **Depth color.** Comparing the bed's distance with the surface's gives the length of water you look through. Red light is removed fastest, then green, then blue, and a little teal is scattered back.
- **Refraction.** The copied picture is looked up slightly to the side, following the tilt of the surface. Anything in front of the water is refused, so blocks above it never smear in.
- **Reflections.** A mirrored ray is followed across the picture at half resolution. It looks at a shrunken copy in which gaps between leaves are filled, and is blended with the last few frames, so it stays steady. If it finds nothing you see sky.
- **Mirrored camera (Ultra).** Nearby terrain is drawn a second time from below the water line, filling in what is off screen.
- **Fresnel.** Water is a mirror at low angles and clear from above. From below, light past a certain angle cannot escape and reflects fully.
- **Open sea.** Modelled on Sea of Thieves. Once per frame the GPU works out tall, sharp-crested waves for a 256-block square that repeats without a seam. Any wide water at sea level gets them; ponds, rivers and shallows stay calm. They settle around you, boats and swimmers, because the game itself still treats the sea as flat.
- **Sea foam.** Foam appears where waves peak, stays behind as the wave moves on, spreads and fades. It is drawn as soft strands that run down the wave. There is none on ponds, rivers, waterfalls or as an outline along shores. It has its own switch and slider.
- **Sea color.** Bright turquoise by day, bluer in the troughs, glowing where sunlight comes through a crest, grey-green in storms.
- **Ripples.** Small waves run over all water. Around you a 64x64 block height map is simulated on the GPU at a fixed 60 steps a second; players, mobs, boats, items and rain push it.
- **Caustics.** Moving cell borders are projected on the bed along the sun's direction, and real ripples bend and focus them. None at night, in rain or in caves.
- **Glints.** A tight, capped highlight towards the sun or moon.
- **Splashes.** An impact throws up one connected sheet, which tears into droplets. Each droplet makes a ripple where it lands.
- **Edge curve.** Close up, water climbs a few centimetres up what it touches.
- **Waterfalls.** Clear falling water that gently bends the view, with ripples where it lands.
- **Underwater.** The water glows in its own color instead of hiding things in flat fog: bright overhead and towards the sun,
  deeper blue below. Sunbeams follow a moving light pattern of the surface, drawn at half size and smoothed. They stop under
  land, fade with depth, are faint by moonlight and absent in rain. Specks and bubbles drift by and light up inside the beams.
  Seen from below, the surface is a bright round window with a mirror around it.
  While your head is under water the game's light levels are raised so the sea floor stays visible 15 blocks down and deeper.
  This only happens under open sky; flooded caves stay dark. It is a picture setting on your side: mobs, spawning and the
  server never notice. Blindness and Darkness keep the game's own view.
  Simplified: the beams use a repeating pattern, not the exact waves above you, and a cave you look into from the open sea
  also looks a little brighter than it is.
