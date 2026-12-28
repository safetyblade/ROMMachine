"""Append the reviewed Bright Editions without reordering any existing records."""
import json
from pathlib import Path
root = Path(__file__).resolve().parent
def read(key):
    return json.loads((root/(key+'.json')).read_text())

def extend(art,parts,presets,collections,mods,counts,inventory,overlays):
    def rows(group,items):
        assert len(items)==12,group
        if group in inventory:
            entry=inventory[group]
            entry['activate'].extend(x['id'] for x in items)
            entry['expectedMinimum']+=len(items)
        for x in items:
            for k in ('source','sceneSource'):
                if k in x:x[k]='bright/'+x[k]
        return items
    for field,key in [('patterns','pattern'),('stamps','stamp'),('materialFinishes','finish'),
                      ('playerProfileBanners','player'),('shelfSectionBanners','section')]:
        art[field]+=rows(key,read('appearance-assets')[field])
    for key,items in read('carty-expansion')['components'].items():
        if items:parts['components'][key]+=rows(key,items)
    presets['standard']+=rows('standard',read('preset-catalogue')['standard'])
    designs=rows('designer',read('collections')['collections'])
    collections+=designs
    counts['designerCollections']=len(collections)
    overlays+=rows('overlays',read('overlay-specs')['overlays'])
    modules=read('modular-presets')['recipes']
    mods+=modules
    for k,key in [('handheld','hardware'),('cartridge','cartridges'),('application','interface'),('shelf','shelf')]:
        rows(key,[x[k] for x in modules])
    lights=read('lighting-recipes')['recipes']
    assert len(lights)==24
    rows('lighting',lights[:12])
    rows('lighting',lights[12:])
    details=read('detail-colours')['collections']
    for c,m,d,y in zip(designs,modules,details,lights):
        assert c['id']==m['id']==d['collectionId']
        assert d['colours']==m['handheld']['detailColours'] and len(d['colours'])==8
        assert c['lightingRecipeId']==y['id'] and not y['defaultEnabled']
    return lights,details
