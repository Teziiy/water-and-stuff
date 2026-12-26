"""Turns MODRINTH.md into the HTML that the CurseForge description editor takes: python branding/curseforge.py > CURSEFORGE.html"""
import re
import sys

import markdown

LINKS = {'modrinth.com/mod/fabric-api': 'www.curseforge.com/minecraft/mc-mods/fabric-api',
         'modrinth.com/mod/modmenu': 'www.curseforge.com/minecraft/mc-mods/modmenu',
         'modrinth.com/mod/sodium': 'www.curseforge.com/minecraft/mc-mods/sodium',
         'modrinth.com/mod/iris': 'www.curseforge.com/minecraft/mc-mods/irisshaders',
         'modrinth.com/shader/complementary-reimagined': 'www.curseforge.com/minecraft/shaders/complementary-reimagined'}

s = open('MODRINTH.md', encoding='utf-8').read()
for a, b in LINKS.items():
    s = s.replace(a, b)
assert 'modrinth' not in s
s = s.replace('<div align="center">', '<div align="center" markdown="1">')
s = re.sub(r'</?sub>', '', s)
# the editor only keeps widths in pixels; full-width pictures fit by themselves
s = s.replace(' width="49%"', ' width="370"').replace(' width="100%"', '')
h = markdown.markdown(s, extensions=['tables', 'md_in_html'])
# the editor drops align on a div, so every paragraph carries its own
out = []
for part in re.split(r'(<div align="center">.*?</div>)', h, flags=re.S):
    m = re.match(r'<div align="center">(.*?)</div>', part, re.S)
    if m:
        body = m[1].strip()
        body = body if body.startswith('<p>') else f'<p>{body}</p>'
        part = body.replace('<p>', '<p style="text-align: center;">')
    out.append(part)
sys.stdout.reconfigure(encoding='utf-8', newline='\n')
print(''.join(out))
