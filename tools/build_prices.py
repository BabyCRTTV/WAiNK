"""Build offline U.S. listing index from AutoMarketAPI, release eb3dc435dfdcb23eeae258bab115bd04e14a78a7.
Usage: python -m pip install duckdb
curl -fL https://huggingface.co/datasets/KTHESAT/usa-used-car-market-cars-com/resolve/eb3dc435dfdcb23eeae258bab115bd04e14a78a7/usa_used_cars_carscom_1_6m.parquet -o us.parquet
python build_prices.py
"""
import collections, duckdb, html, hashlib, re
from pathlib import Path
p = Path('us.parquet')
if hashlib.sha256(p.read_bytes()).hexdigest() != '96d2b3f7b1eb4ff12cee22914313ebfe50fba8809e37e4e98389e0aa2b6e43e3': raise ValueError('Unexpected source version')
from families import model_families
aliases=collections.defaultdict(lambda:collections.defaultdict(list))
# Select one listing per VIN, discarding filler prices, missing mileage,
# implausible values and vehicles not explicitly marked used.
cursor=duckdb.connect().execute("""
WITH filtered AS (
  SELECT make, model, year, trim, mileage_miles, price_usd, vin, last_checked_at, id
  FROM 'us.parquet'
  WHERE stock_type='Used' AND price_usd BETWEEN 1000 AND 3000000
  AND mileage_miles BETWEEN 20 AND 500000 AND make<>'' AND model<>'' AND year BETWEEN 1940 AND 2027
  AND length(vin)=17 AND last_checked_at::date = DATE '2026-10-17'
  QUALIFY row_number() OVER (PARTITION BY vin ORDER BY last_checked_at DESC, id DESC) = 1
)
SELECT make, model, year, list(struct_pack(tr:=trim, mi:=mileage_miles, pr:=price_usd) ORDER BY mileage_miles,price_usd,trim) pairs
FROM filtered
GROUP BY make,model,year HAVING count(*) >= 3 ORDER BY lower(make),lower(model),year DESC
""")

def sanitize(x):
    return re.sub(r'[\s|]+',' ',html.unescape(x or '')).strip()
def key(x):
    return re.sub(r'[^a-z0-9+]','',x.lower())
makes,models,years,tags=set(),set(),set(),set()
n,nt=0,0
with open('prices.tsv','w',encoding='utf8',newline='') as f:
    while True:
        row=cursor.fetchone()
        if row is None:break
        make,model,year,entries=row
        make=sanitize(make)
        model=sanitize(model)
        groups=collections.defaultdict(list)
        names={}
        for x in entries:
            # Round to 100 mi and $50 and discard all identifying/seller fields.
            trim=sanitize(x["tr"])
            trim=names.setdefault(trim.casefold(),trim)
            pair=((x["mi"]+50)//100,(x["pr"]+25)//50)
            groups[trim].append(pair)
            for family,sub in model_families(make,model,trim):
                aliases[make,family,year][sub].append(pair)
        # Rare trims can support an all-trims estimate, not a trim-specific price.
        for name in list(groups):
            if name and len(groups[name])<3:
                groups[''].extend(groups.pop(name))
        fields=[make,model,str(year)]
        for name in sorted(groups,key=str.casefold):
            entries=sorted(groups[name])
            n+=len(entries)
            if name: nt+=1
            # Each block is a trim followed by sorted pairs in 100 mi : $50 units.
            fields.append(name+'|'+','.join(f'{m}:{p}' for m,p in entries))
        f.write('\t'.join(fields)+'\n')
        makes.add(make)
        models.add((make,model))
        years.add((make,model,year))
        t=(key(make),key(model),year)
        if t in tags: print('Name collision',t)
        tags.add(t)
print('Makes, models, years, trims, listings:',len(makes),len(models),len(years),nt,n)

with open('prices.tsv','a',encoding='utf8',newline='') as f:
    for (make,model,year),groups in sorted(aliases.items()):
        if (key(make),key(model),year) in tags:continue
        if sum(map(len,groups.values()))<3:continue
        for name in list(groups):
            if name and len(groups[name])<3:groups[''].extend(groups.pop(name))
        fields=[make,model,str(year)]
        for name in sorted(groups,key=str.casefold):
            fields.append(name+'|'+','.join(f'{m}:{p}' for m,p in sorted(groups[name])))
        f.write('\t'.join(fields)+'\n')
