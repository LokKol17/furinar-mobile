import sys, re, json, subprocess, colorsys, math
from pathlib import Path
import numpy as np
D = Path(__file__).parent
fonte = Path(sys.argv[1]).read_text()
fonte = fonte.replace(', 1080, 10, 24', ', 1080, 1, 1', 1)
sys.argv = ['x', str(D/'trabalho'), 'en', '1']
ns = {'__name__': 'demo', '__file__': 'x'}
exec(compile(fonte, 'preparar', 'exec'), ns)
def oklch(r, g, b):
    l = [c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4 for c in (r, g, b)]
    m = np.cbrt(np.array([[.4122214708,.5363325363,.0514459929],[.2119034982,.6806995451,.1073969566],[.0883024619,.2817188376,.6299787005]]) @ l)
    L, a, bb = np.array([[.2104542553,.793617785,-.0040720468],[1.9779984951,-2.428592205,.4505937099],[.0259040371,.7827717662,-.808675766]]) @ m
    return float(L), float(math.hypot(a, bb)), float(math.degrees(math.atan2(bb, a)) % 360)
cores = {}
for album, (artista, ano, desenho, faixas) in ns['ALBUNS'].items():
    svg = ns['capa'](desenho)
    (D/'capas'/f'{desenho}.svg').write_text(svg)
    png = D/'capas'/f'{desenho}.png'
    subprocess.run(['rsvg-convert', '-w', '900', '-h', '900', '-o', png, D/'capas'/f'{desenho}.svg'], check=True)
    raw = subprocess.run(['magick', png, '-resize', '64x64!', '-depth', '8', 'rgb:-'], capture_output=True, check=True).stdout
    px = np.frombuffer(raw, np.uint8).reshape(-1, 3)
    peso, soma = [0]*24, [np.zeros(3) for _ in range(24)]
    for p in px:   # o mesmo histograma de matiz de src/capa.rs
        h, s, v = colorsys.rgb_to_hsv(*(p/255)); w = s*v
        if w < .04: continue
        k = int(h*24) % 24; peso[k] += w; soma[k] += p*w
    k = int(np.argmax(peso)); media = soma[k]/peso[k]/255
    h, s, _ = colorsys.rgb_to_hsv(*media)
    cores[desenho] = [round(x, 4) for x in oklch(*colorsys.hsv_to_rgb(h, max(s, .45), .92))]
(D/'cores.json').write_text(json.dumps(cores, indent=1)); print(cores)
ns['fundo'](D/'mar.webp')
subprocess.run(['magick', str(D/'mar.webp')+'[0]', D/'mar.png'], check=True)
