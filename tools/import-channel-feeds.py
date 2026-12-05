#!/usr/bin/env python3
"""Import exact regional sort aliases from a reviewed local iptv-org feeds.csv.

No network, streams or numbering are imported. Review the diff before regeneration.
"""
import argparse, collections, csv, hashlib, json, pathlib, re

ROOT=pathlib.Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('csv', type=pathlib.Path)
args=parser.parse_args()
rows=list(csv.DictReader(args.csv.open(encoding='utf-8')))
source=ROOT/'data/channel-order-profiles.json'
data=json.loads(source.read_text())
networks={
    'US':{'ABC':'ABC.us','CBS':'CBS.us','NBC':'NBC.us','Fox':'Fox.us','PBS':'PBS.us','The CW':'TheCW.us'},
    'CA':{'CBC':'CBCTelevision.ca','CTV':'CTV.ca','Global':'GlobalTelevisionNetwork.ca','Citytv':'Citytv.ca'},
    'GB':{'BBC One':'BBCOne.uk','BBC Two':'BBCTwo.uk','ITV1':'ITV1.uk'},
    'DE':{'NDR Fernsehen':'NDRFernsehen.de','BR Fernsehen':'BRFernsehen.de','WDR Fernsehen':'WDRFernsehen.de','MDR Fernsehen':'MDRFernsehen.de','RBB Fernsehen':'RBBFernsehen.de','SWR Fernsehen':'SWRFernsehen.de'}
}
extra={}
for country,mapping in networks.items():
    candidates=collections.defaultdict(set)
    for network,channel in mapping.items():
        for row in rows:
            if row['channel']!=channel:continue
            for feed in [row['name']]+row['alt_names'].split(';'):
                feed=re.sub(r'\s+(HD|SD|FHD|UHD)$','',feed).strip()
                if not feed or feed in ('HD','SD','FHD','UHD','Main','International'):continue
                if country in ('US','CA'):
                    # Only explicit call signs. East/West and generic time zones are not aliases.
                    if not re.fullmatch(r'[KCW][A-Z0-9]{2,6}(?:-(?:TV|DT|LD|LP|CD|D))?',feed):continue
                    calls={feed,re.sub(r'-(?:TV|DT|LD|LP|CD|D)$','',feed)}
                    for call in calls:
                        candidates[call].add(network)
                        candidates[network+' '+call].add(network)
                        candidates[network+' ('+call+')'].add(network)
                else:
                    # Exact known region labels, never prefix/fuzzy matching.
                    candidates[network+' '+feed].add(network)
                    if network=='BBC One':candidates['BBC1 '+feed].add(network)
                    if network=='BBC Two':candidates['BBC2 '+feed].add(network)
                    if country=='DE':candidates[network.replace(' Fernsehen','')+' '+feed].add(network)
    extra[country]={network:sorted(name for name,owners in candidates.items() if owners=={network}) for network in mapping}
data['regionalAliases']=extra
data['sources']['feeds']={'title':'iptv-org exact regional feed names and network affiliations (Unlicense)',
    'url':'https://github.com/iptv-org/database/blob/master/data/feeds.csv',
    'checked':data['reviewed'],'sha256':hashlib.sha256(args.csv.read_bytes()).hexdigest(),
    'use':'Exact regional sort aliases only. Ambiguous bare call signs omitted; no streams or EPG URLs.'}
source.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
print(sum(len(names) for country in extra.values() for names in country.values()),'exact regional aliases imported; review the catalogue diff.')
