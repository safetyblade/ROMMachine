"""Offline artwork build. Requires Inkscape 1.2 and Pillow. No network resources."""
from pathlib import Path

import io,subprocess,hashlib,json,sys
from concurrent.futures import ThreadPoolExecutor
root=Path(__file__).resolve().parent
dst=root.parents[1]/'lemuroid-app/src/main/res/drawable-nodpi'
dst.mkdir(exist_ok=True,parents=True)
images=[]
for group,width in [('backgrounds',288),('shelf-banners',900),('profile-banners',810),('scenes',720)]:
 for source in sorted((root).glob('*/'+group+'/*.svg')):
  images.append((source,width, dst/('c07_'+group.split('-')[0]+'_'+source.stem.replace('-','_')+'.webp')))
def digest(file):return hashlib.sha256(file.read_bytes()).hexdigest()
def render(item):
 source,width,out=item
 if '--write' in sys.argv:
  from PIL import Image
  raw=subprocess.check_output(['inkscape',str(source),'-w',str(width),'--export-type=png','--export-filename=-'])
  im=Image.open(io.BytesIO(raw)).convert('RGBA')
  assert im.getbbox() and im.width==width and len(im.getcolors(1000000))>3
  im.save(out,lossless=True,method=5)
 return [source.relative_to(root).as_posix(),digest(source),out.name,digest(out)]
with ThreadPoolExecutor(4) as pool:
 data=json.dumps(list(pool.map(render,images)),indent=2)+'\n'
lock=root/'artwork.lock.json'
if '--write' in sys.argv:lock.write_text(data)
else:assert lock.read_text()==data
