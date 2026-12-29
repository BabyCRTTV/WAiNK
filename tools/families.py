"""Build additional, opt-in series and performance trim lookups for broad model labels.
All observations come from the same exact source data. The aggregate lookup never
adds observations to the vehicle-specific lookup.
"""
import re
from collections import defaultdict

def model_families(make, model, trim):
    t=trim.casefold()
    if make=='Lexus' and re.match(r'^[A-Z]{2} [0-9]',model):
        yield model[:2],model
    if make=='BMW' and re.fullmatch(r'M?[1-8]\d{2}[de]?',model):
        yield model.lstrip('M')[0]+' Series',model
    if make=='BMW' and model.startswith('3') and model.endswith('Gran Turismo'):
        yield '3 Series GT', model
    if make=='Chevrolet' and model in ['Silverado 1500','Silverado 2500','Silverado 3500']:
        yield 'Silverado',model
    if make=='Ford' and model in ['F-250','F-350','F-450']: yield 'Super Duty',model
    if make=='Ford' and model in ['Transit-150','Transit-250','Transit-350']: yield 'Transit',model
    if make=='GMC' and model in ['Sierra 1500','Sierra 2500','Sierra 3500']: yield 'Sierra',model
    if make=='GMC' and model in ['HUMMER EV Pickup','HUMMER EV SUV']: yield 'HUMMER EV',model
    if make=='RAM' and model in ['2500','3500']: yield '2500/3500',model
    if make=='RAM' and model in ['ProMaster 1500','ProMaster 2500','ProMaster 3500']: yield 'ProMaster',model
    if make=='INFINITI' and model in ['G25','G25x','G37','G37x']: yield 'G25/G37',model
    if make=='INFINITI' and model in ['M35','M35h','M35x','M37','M37x','M45']: yield 'M',model
    if make=='Mercedes-Benz':
        for family in ['CLA','GLA','GLB','GLC','GLE','GLS','EQB','EQE','EQS','Maybach GLS','Maybach S','AMG SL']:
            if model.startswith(family+' ') or model==family+'-Class':
                yield family,model
    if make=='Acura' and model=='NSX' and t=='type s':yield 'NSX Type S',''
    if make=='Alfa Romeo' and model in ['Giulia','Stelvio'] and t=='quadrifoglio':yield model+' Quadrifoglio',''
    if make=='Aston Martin' and model=='DBX' and t.startswith('707'):yield 'DBX707',''
    if make=='Cadillac' and model in ['CT4-V','CT5-V'] and 'blackwing' in t:yield model+' Blackwing',''
    if make=='Chevrolet':
        if model=='Camaro' and t=='zl1':yield 'Camaro ZL1',''
        if model=='Corvette':
            if t.startswith('z06'):yield 'Corvette Z06',''
            if t in ['zr1','zr-1']:yield 'Corvette ZR1',''
    if make=='Dodge' and model in ['Challenger','Charger','Durango']:
        if t.startswith('srt hellcat'):yield model+' SRT Hellcat',trim
        if t=='srt demon':yield model+' SRT Demon',''
    if make=='Ferrari' and model=='California' and t=='t':yield 'California T',''
    if make=='Ford' and model=='F-150' and 'raptor' in t:yield 'F-150 Raptor',trim
    if make=='Jeep':
        if model=='Grand Cherokee' and t=='trackhawk':yield 'Grand Cherokee Trackhawk',''
        if model in ['Wrangler','Wrangler Unlimited'] and 'rubicon 392' in t:yield 'Wrangler Rubicon 392',''
    if make=='Lamborghini' and model=='Urus' and t=='performante':yield 'Urus Performante',''
    if make=='Nissan' and model in ['GT-R','Z'] and 'nismo' in t:yield model+' NISMO',''
    if make=='Porsche':
        if model=='718 Cayman' and t=='gt4':yield '718 Cayman GT4',''
        if model=='911':
            if t in ['911 gt3','gt3','gt3 w/touring package']:yield '911 GT3',''
            if t=='gt3 rs':yield '911 GT3 RS',''
            if t=='gt2 rs':yield '911 GT2 RS',''
            if t in ['turbo s','911 turbo s','turbo s cabriolet']:yield '911 Turbo S',''
    if make=='RAM' and model=='1500' and t=='trx':yield '1500 TRX',''
    if make=='MINI' and model=='Hardtop' and 'john cooper works' in t:yield 'Cooper JCW',''
    if make=='MINI' and model=='Countryman' and 'john cooper works' in t:yield 'Countryman JCW',''
