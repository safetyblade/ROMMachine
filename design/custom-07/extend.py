"""Load reviewed CUSTOM-07 sources without changing any previously published recipe."""
import json
from pathlib import Path

base = Path(__file__).resolve().parent
def load(folder, name):
    return json.loads((base/folder/(name+'.json')).read_text())

def extend(art, parts, presets, collections, mods, counts, inventory):
    overlays = {}
    for folder in ('three-kingdoms', 'console-heritage', 'media-forms'):
        def rows(items):
            return [dict(x, source=folder+'/'+x['source']) if 'source' in x else x for x in items]
        layers = load(folder,'carty-expansion')
        assert layers['colourRoles']==parts['colourRoles']
        for k,items in layers['components'].items():
            parts['components'][k].extend(rows(items))
        presets['standard'].extend(load(folder,'preset-catalogue')['standard'])
        if folder=='media-forms':continue
        for k,items in load(folder,'appearance-assets').items():
            if k in art and isinstance(items,list):art[k].extend(rows(items))
        for x in load(folder,'collections')['collections']:
            x['sceneSource']=folder+'/'+x['sceneSource']
            collections.append(x)
        mods.extend(load(folder,'modular-presets')['recipes'])
    for folder in ('overlay-refinement','overlay-refinement-wave2','console-heritage'):
        for x in load(folder,'overlay-specs' if folder=='console-heritage' else 'catalogue')['overlays']:
            cid=x['collectionId']
            assert cid not in overlays
            overlays[cid]=x
            if 'refinedPatternId' not in x:continue
            for k in ['pattern','stamp']:
                art[k+'s'].append(dict(id=x['refined'+k.title()+'Id'],label=x['overlayName']+' '+k,
                    source=folder+'/'+x[k+'Source']))
            old=next(a for a in art['materialFinishes'] if a['id']==x['legacyFinishId'])
            x['refinedFinishId']=x['refinedPatternId'].removesuffix('-pattern')+'-finish'
            art['materialFinishes'].append(dict(old,id=x['refinedFinishId'],label=x['overlayName'],
                patternId=x['refinedPatternId'],patternOpacity=x['patternAlpha']))
    assert len(overlays)==54 and len(collections)==len(mods)==55
    counts['designerCollections']=len(collections)
    rows={**parts['components'],'standard':presets['standard'],'designer':collections,
          'pattern':art['patterns'],'stamp':art['stamps'],'finish':art['materialFinishes'],
          'player':art['playerProfileBanners'],'section':art['shelfSectionBanners']}
    for key,domain in [('hardware','handheld'),('cartridges','cartridge'),('interface','application'),('shelf','shelf'),('lighting','lighting')]:
        rows[key]=[x[domain] for x in mods]
    for k,items in rows.items():
        record=inventory[k]
        ids=[x['id'] for x in items]
        assert ids[:len(record['activate'])]==record['activate'] or set(record['activate'])<=set(ids)
        record['expectedMinimum']=len(record['preserve'])+len(ids)
        record['activate']=ids
    return list(overlays.values())
