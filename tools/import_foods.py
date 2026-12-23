"""Generate the offline Nouri index from USDA FoodData Central CSV zip downloads.
Place FoodData_Central_sr_legacy_food_csv_2018-04.zip and
FoodData_Central_survey_food_csv_2024-10-31.zip in build/food as sr.zip and survey.zip.
No credentials, network access, or runtime parsing of raw USDA archives required.
"""
from pathlib import Path
import csv
import io
import re
import zipfile
from collections import defaultdict

root = Path(__file__).resolve().parents[1]
# IDs in Metric order. Do not impute missing nutrients or replace them with zero.
fields = [1008,1003,1005,1004,1079,2000,1093,None,None,None,None,1235,1258,1292,
          1293,1257,1253,1057,1092,1087,1089,1090,1095,1106,1162,1114,1178,1109,1185,1177]
# Display titles, local names and common serving weights (grams). "Filled" is a
# USDA composite, not a claim that all masala dosa recipes have the same macros.
common = {
    173944: ('Banana','kela pazham موز പഴം banana raw bananas','1 medium',118),
    174906: ('Banana bread','loaf slice cake','1 slice',60),
    2709215: ('Apple','apples fruit','1 medium',182),
    2709242: ('Mango','mangoes aam','1 cup',165),
    2708408: ('Steamed rice','white cooked chawal choru rice അരി ചോറ്','1 cup',158),
    173423: ('Fried egg','eggs mutta breakfast','1 large',46),
    2705385: ('Whole milk','milk full fat','1 cup',244),
    171477: ('Roasted chicken breast','chicken breasts skinless','1 portion',100),
    2709129: ('Masala dosa','filled dosa dosai dosha thosai ദോശ','1 dosa',180),
    2708347: ('Plain dosa','dosai dosha thosai ദോശ','1 medium',80),
    2708346: ('Idli','idly ഇട്ലി','1 piece',50),
    2706538: ('Chicken biryani','biriyani biriani briyani biryani rice ബിരിയാണി برياني','1 plate',350),
    2706490: ('Meat biryani','biriyani biriani mutton','1 plate',350),
    2708985: ('Vegetable biryani','veg biriyani biriani','1 plate',350),
    2707613: ('Naan','naan bread','1 naan',90),
    171844: ('Chapati','roti chapathi ചപ്പാത്തി','1 piece',45),
    2707402: ('Hummus','chickpea حمص','2 tbsp',30),
    2707408: ('Falafel','felafel فلافل','1 piece',20),
    2708969: ('Salmon sushi','nigiri','1 piece',35),
    2708544: ('Chicken burrito','rice cheese','1 burrito',240),
    2710386: ('Latte','coffee','1 cup',240),
}
regions = {
    'South Indian': ('dosa','idli','curry','chapati','biryani','naan','indian','pazham','chana masala','dal tadka','masala chai','coconut chutney','tomato chutney'),
    'Middle Eastern': ('falafel','hummus','shawarma','kebab','kabsa','pita','tabbouleh','karak','baklava'),
    'East Asian': ('sushi','ramen','miso','kimchi','teriyaki','fried rice','tofu','dumpling','lo mein','wonton','sashimi'),
    'Mediterranean': ('tzatziki','greek','pesto','bruschetta','paella','risotto','couscous','gnocchi','tiramisu','feta'),
    'Latin American': ('arroz','burrito','taco','tortilla','salsa','arepa','empanada','quesadilla','guacamole','tamale','puerto rican'),
}
# Nouri recipes use edible ingredient weights in g per serving. These are
# estimates only, never labeled as individual USDA foods.
recipes = [
    ('Masala chai','tea indian ചായ','1 cup',{2710488:70,2705385:100,169655:8}),
    ('Pazham pori','banana fritter kerala ethakka appam പഴംപൊരി','1 piece',{169130:45,168894:15,172336:6,169655:2}),
    ('Dal tadka','dal lentils dhal daal','1 bowl',{172421:150,170457:25,170000:20,172336:5}),
    ('Chana masala','chole chickpeas','1 bowl',{173757:145,170457:30,170000:20,172336:5}),
    ('Karak chai','tea شاي','1 cup',{2710488:60,2705385:110,169655:12}),
    ('Chicken kabsa','rice كبسة','1 plate',{168878:200,171477:100,170457:25,170000:15,172336:10}),
    ('Arroz con pollo','chicken rice','1 plate',{168878:180,171477:100,170457:40,170000:20,171413:10}),
    # Example 2 tbsp servings, not an assertion about the cook's recipe.
    ('Coconut chutney','thenga chammanthi nariyal chatni','2 tbsp',{170169:14,2710707:12,173756:2,172336:1,170497:0.5,173468:0.5}),
    ('Tomato chutney','thakkali chatni','2 tbsp',{170457:21,170000:5,172336:2,169230:1,170497:0.5,173468:0.5}),
]
catalog = {}
for file in ('survey','sr'):
    with zipfile.ZipFile(root/'build/food'/(file+'.zip')) as z:
        def rows(name):
            path = next(n for n in z.namelist() if n.split('/')[-1] == name+'.csv')
            with io.TextIOWrapper(z.open(path),encoding='utf-8-sig') as stream:
                yield from csv.DictReader(stream)
        amounts = defaultdict(dict)
        # October 2024 FNDDS uses nutrient numbers, SR uses FDC identifiers.
        numbers = {n['nutrient_nbr']:int(n['id']) for n in rows('nutrient')}
        for n in rows('food_nutrient'):
            field = numbers.get(n['nutrient_id'], -1) if file == 'survey' else int(n['nutrient_id'])
            if field in fields and n['amount'] and float(n['amount'])>=0:
                amounts[int(n['fdc_id'])][field] = float(n['amount'])
        portions = defaultdict(list)
        for row in rows('food_portion'):
            wt = float(row['gram_weight'] or '0')
            unit = row['portion_description'] or (row['amount']+' '+row['modifier'])
            unit = unit.split(' (')[0].strip()
            if 1 <= wt <= 900 and len(unit)<=25 and re.match(r'^1 [a-zA-Z]',unit) and not re.search('NFS|NS as|inch|quantity|nlea',unit,re.I):
                rank = 0 if 'medium' in unit else 1 if unit in ['1 cup','1 piece','1 serving','1 slice','1 large'] else 2
                portions[int(row['fdc_id'])].append((rank,unit,wt))
        for row in rows('food'):
            fid = int(row['fdc_id'])
            if 1008 not in amounts[fid] or fid == 2709224: continue
            _,unit,wt = min(portions[fid],default=(3,'Per 100 g',100))
            name = ' '.join(row['description'].split())
            display,alias,unit,wt = common.get(fid,(name,'',unit,wt))
            catalog[fid] = [display,(alias+' '+name if display!=name else '').strip(),unit,wt,amounts[fid]]
for i,(name,aliases,unit,parts) in enumerate(recipes):
    wt = sum(parts.values())
    facts = {m:sum(catalog[k][4][m]*g for k,g in parts.items())/wt
             for m in fields if m and all(m in catalog[k][4] for k in parts)}
    assert 1008 in facts
    catalog[-i-1] = [name,aliases,unit,wt,facts]
with (root/'app/src/main/assets/foods.tsv').open('w',encoding='utf-8',newline='\n') as out:
    for fid in dict.fromkeys([*common,*catalog]):
        name,aliases,unit,wt,facts = catalog[fid]
        region = next((r for r,words in regions.items() if any(word in name.lower() for word in words)),'')
        values = [f'{facts[m]:.7g}' if m in facts else '' for m in fields]
        print(fid,name,aliases,unit,f'{wt:g}',region,','.join(values),sep='\t',file=out)
print(len(catalog),'searchable foods')
