"""Writes sagas.json, the one list of sagas the TV, the phone and the PC come with. Run it from the repo's root, then copy
launcher/src/main/assets/sagas.json to the PC's assets/sagas/. With MovieLens' links.csv and movies.csv in /tmp/ml, each
film's number and year are checked against them."""
import os
import json,csv
T={}
def t(key,id,name,year,season=None,type=None):
    T[key]=dict(id=id,type=type or ('series' if season else 'movie'),name=name,year=year,**({'season':season} if season else {}))
S=[]
def films(s):
    out=[]
    for l in s.strip().splitlines():
        id,y,n=l.strip().split(' ',2)
        k=id; ty=None; se=None
        if ':' in id: id,x=id.split(':'); ty='series'; se=None if x=='*' else int(x)
        t(k,id,n,int(y),se,ty); out.append(k)
    return out
def saga(id,name,color,chapters,story=None,pic=None):
    r=[{'name':'Release order','chapters':[{'name':c,'titles':films(l)} for c,l in chapters]}]
    allk=[k for c in r[0]['chapters'] for k in c['titles']]
    if story:
        ch=[{'name':c,'titles':l.split()} for c,l in story]
        ks=[k for c in ch for k in c['titles']]
        assert sorted(ks)==sorted(allk),(id,set(ks)^set(allk),[k for k in ks if ks.count(k)>1])
        r.append({'name':'Story order','chapters':ch})
    assert len(set(allk))==len(allk),id
    S.append({'id':id,'name':name,'color':color,'picture':pic or allk[0].split(':')[0],'titles':{k:T[k] for k in allk},'routes':r})

saga('marvel','Marvel Cinematic Universe','E62429',[('Phase One','''tt0371746 2008 Iron Man
tt0800080 2008 The Incredible Hulk
tt1228705 2010 Iron Man 2
tt0800369 2011 Thor
tt0458339 2011 Captain America: The First Avenger
tt0848228 2012 The Avengers'''),('Phase Two','''tt1300854 2013 Iron Man 3
tt1981115 2013 Thor: The Dark World
tt1843866 2014 Captain America: The Winter Soldier
tt2015381 2014 Guardians of the Galaxy
tt2395427 2015 Avengers: Age of Ultron
tt0478970 2015 Ant-Man'''),('Phase Three','''tt3498820 2016 Captain America: Civil War
tt1211837 2016 Doctor Strange
tt3896198 2017 Guardians of the Galaxy Vol. 2
tt2250912 2017 Spider-Man: Homecoming
tt3501632 2017 Thor: Ragnarok
tt1825683 2018 Black Panther
tt4154756 2018 Avengers: Infinity War
tt5095030 2018 Ant-Man and the Wasp
tt4154664 2019 Captain Marvel
tt4154796 2019 Avengers: Endgame
tt6320628 2019 Spider-Man: Far from Home'''),('Phase Four','''tt3480822 2021 Black Widow
tt9376612 2021 Shang-Chi and the Legend of the Ten Rings
tt9032400 2021 Eternals
tt10872600 2021 Spider-Man: No Way Home
tt9419884 2022 Doctor Strange in the Multiverse of Madness
tt10648342 2022 Thor: Love and Thunder
tt9114286 2022 Black Panther: Wakanda Forever'''),('Phase Five','''tt10954600 2023 Ant-Man and the Wasp: Quantumania
tt6791350 2023 Guardians of the Galaxy Vol. 3
tt10676048 2023 The Marvels
tt6263850 2024 Deadpool & Wolverine
tt14513804 2025 Captain America: Brave New World
tt20969586 2025 Thunderbolts*'''),('Phase Six','''tt10676052 2025 The Fantastic Four: First Steps
tt22084616 2026 Spider-Man: Brand New Day
tt21357150 2026 Avengers: Doomsday''')],
[('Before the Avengers','tt0458339 tt4154664 tt0371746 tt1228705 tt0800080 tt0800369 tt0848228'),
('The team grows','tt1981115 tt1300854 tt1843866 tt2015381 tt3896198 tt2395427 tt0478970'),
('The road to Thanos','tt3498820 tt3480822 tt1825683 tt2250912 tt1211837 tt3501632 tt5095030 tt4154756 tt4154796'),
('After Endgame','tt9376612 tt6320628 tt10872600 tt9032400 tt9419884 tt10648342 tt9114286 tt10954600 tt6791350 tt10676048'),
('The road to Doomsday','tt6263850 tt14513804 tt20969586 tt10676052 tt22084616 tt21357150')],'tt0848228')
saga('star-wars','Star Wars','FFD23F',[('The original trilogy','''tt0076759 1977 Star Wars: Episode IV - A New Hope
tt0080684 1980 Star Wars: Episode V - The Empire Strikes Back
tt0086190 1983 Star Wars: Episode VI - Return of the Jedi'''),('The prequels','''tt0120915 1999 Star Wars: Episode I - The Phantom Menace
tt0121765 2002 Star Wars: Episode II - Attack of the Clones
tt0121766 2005 Star Wars: Episode III - Revenge of the Sith
tt0458290:* 2008 Star Wars: The Clone Wars
tt2930604:* 2014 Star Wars: Rebels'''),('The sequels','''tt2488496 2015 Star Wars: Episode VII - The Force Awakens
tt3748528 2016 Rogue One: A Star Wars Story
tt2527336 2017 Star Wars: Episode VIII - The Last Jedi
tt3778644 2018 Solo: A Star Wars Story
tt2527338 2019 Star Wars: Episode IX - The Rise of Skywalker'''),('The series','''tt8111088:* 2019 The Mandalorian
tt12708542:* 2021 Star Wars: The Bad Batch
tt13668894:* 2021 The Book of Boba Fett
tt8466564:* 2022 Obi-Wan Kenobi
tt9253284:* 2022 Andor
tt13622776:* 2023 Ahsoka
tt12262202:* 2024 The Acolyte
tt20600980:* 2024 Skeleton Crew
tt30825738 2026 Star Wars: The Mandalorian and Grogu''')],
[('Fall of the Jedi','tt12262202:* tt0120915 tt0121765 tt0458290:* tt0121766'),
('The Empire','tt12708542:* tt3778644 tt8466564:* tt9253284:* tt2930604:* tt3748528 tt0076759 tt0080684 tt0086190'),
('The New Republic','tt8111088:* tt13668894:* tt13622776:* tt20600980:* tt30825738'),
('The First Order','tt2488496 tt2527336 tt2527338')])
saga('breaking-bad','Breaking Bad','62B245',[('Walter White','\n'.join(f'tt0903747:{i} {y} Breaking Bad' for i,y in ((1,2008),(2,2009),(3,2010),(4,2011),(5,2012)))),
('Jimmy McGill','\n'.join(f'tt3032476:{i} {y} Better Call Saul' for i,y in ((1,2015),(2,2016),(3,2017),(4,2018)))),
('Jesse Pinkman','tt9243946 2019 El Camino: A Breaking Bad Movie'),
('Saul Goodman','\n'.join(f'tt3032476:{i} {y} Better Call Saul' for i,y in ((5,2020),(6,2022))))],
[('Jimmy McGill',' '.join(f'tt3032476:{i}' for i in range(1,7))),('Walter White',' '.join(f'tt0903747:{i}' for i in range(1,6))),('Jesse Pinkman','tt9243946')])
saga('rocky','Rocky','E8364F',[('Rocky','''tt0075148 1976 Rocky
tt0079817 1979 Rocky II
tt0084602 1982 Rocky III
tt0089927 1985 Rocky IV
tt0100507 1990 Rocky V
tt0479143 2006 Rocky Balboa'''),('Creed','''tt3076658 2015 Creed
tt6343314 2018 Creed II
tt11145118 2023 Creed III''')])
saga('harry-potter','Wizarding World','B98B4E',[('Harry Potter','''tt0241527 2001 Harry Potter and the Sorcerer's Stone
tt0295297 2002 Harry Potter and the Chamber of Secrets
tt0304141 2004 Harry Potter and the Prisoner of Azkaban
tt0330373 2005 Harry Potter and the Goblet of Fire
tt0373889 2007 Harry Potter and the Order of the Phoenix
tt0417741 2009 Harry Potter and the Half-Blood Prince
tt0926084 2010 Harry Potter and the Deathly Hallows: Part 1
tt1201607 2011 Harry Potter and the Deathly Hallows: Part 2'''),('Fantastic Beasts','''tt3183660 2016 Fantastic Beasts and Where to Find Them
tt4123430 2018 Fantastic Beasts: The Crimes of Grindelwald
tt4123432 2022 Fantastic Beasts: The Secrets of Dumbledore''')],
[('Fantastic Beasts','tt3183660 tt4123430 tt4123432'),('Harry Potter','tt0241527 tt0295297 tt0304141 tt0330373 tt0373889 tt0417741 tt0926084 tt1201607')])
saga('middle-earth','Middle-earth','8FA35B',[('The Lord of the Rings','''tt0120737 2001 The Lord of the Rings: The Fellowship of the Ring
tt0167261 2002 The Lord of the Rings: The Two Towers
tt0167260 2003 The Lord of the Rings: The Return of the King'''),('The Hobbit','''tt0903624 2012 The Hobbit: An Unexpected Journey
tt1170358 2013 The Hobbit: The Desolation of Smaug
tt2310332 2014 The Hobbit: The Battle of the Five Armies'''),('The Rings of Power','tt7631058:* 2022 The Lord of the Rings: The Rings of Power')],
[('The Second Age','tt7631058:*'),('The Hobbit','tt0903624 tt1170358 tt2310332'),('The Lord of the Rings','tt0120737 tt0167261 tt0167260')])
saga('fast','Fast & Furious','18A7B5',[('Street racing','''tt0232500 2001 The Fast and the Furious
tt0322259 2003 2 Fast 2 Furious
tt0463985 2006 The Fast and the Furious: Tokyo Drift'''),('The crew','''tt1013752 2009 Fast & Furious
tt1596343 2011 Fast Five
tt1905041 2013 Fast & Furious 6
tt2820852 2015 Furious 7'''),('The family against the world','''tt4630562 2017 The Fate of the Furious
tt6806448 2019 Fast & Furious Presents: Hobbs & Shaw
tt5433138 2021 F9: The Fast Saga
tt5433140 2023 Fast X''')],
[('Brian and Dom','tt0232500 tt0322259 tt1013752 tt1596343 tt1905041'),('After Tokyo','tt0463985 tt2820852 tt4630562 tt6806448 tt5433138 tt5433140')])
saga('x-men','X-Men','3D6FE0',[('The first team','''tt0120903 2000 X-Men
tt0290334 2003 X2: X-Men United
tt0376994 2006 X-Men: The Last Stand
tt0458525 2009 X-Men Origins: Wolverine'''),('A new beginning','''tt1270798 2011 X-Men: First Class
tt1430132 2013 The Wolverine
tt1877832 2014 X-Men: Days of Future Past
tt1431045 2016 Deadpool
tt3385516 2016 X-Men: Apocalypse'''),('The end of an era','''tt3315342 2017 Logan
tt5463162 2018 Deadpool 2
tt6565702 2019 X-Men: Dark Phoenix
tt4682266 2020 The New Mutants
tt6263850 2024 Deadpool & Wolverine''')],
[('Charles and Erik','tt1270798 tt1877832 tt0458525 tt3385516 tt6565702'),('The first team','tt0120903 tt0290334 tt0376994 tt1430132'),('Deadpool and the last ones','tt1431045 tt5463162 tt4682266 tt3315342 tt6263850')])
saga('john-wick','John Wick','C0398B',[('John Wick','''tt2911666 2014 John Wick
tt4425200 2017 John Wick: Chapter 2
tt6146586 2019 John Wick: Chapter 3 - Parabellum
tt10366206 2023 John Wick: Chapter 4'''),('From his world','tt7181546 2025 Ballerina')],
[('John Wick','tt2911666 tt4425200 tt6146586 tt7181546 tt10366206')])
saga('mission','Mission: Impossible','E4572E',[('Ethan Hunt','''tt0117060 1996 Mission: Impossible
tt0120755 2000 Mission: Impossible II
tt0317919 2006 Mission: Impossible III
tt1229238 2011 Mission: Impossible - Ghost Protocol'''),('The Syndicate','''tt2381249 2015 Mission: Impossible - Rogue Nation
tt4912910 2018 Mission: Impossible - Fallout'''),('The Entity','''tt9603212 2023 Mission: Impossible - Dead Reckoning Part One
tt9603208 2025 Mission: Impossible - The Final Reckoning''')])
saga('jurassic','Jurassic Park','D99A2B',[('Jurassic Park','''tt0107290 1993 Jurassic Park
tt0119567 1997 The Lost World: Jurassic Park
tt0163025 2001 Jurassic Park III'''),('Jurassic World','''tt0369610 2015 Jurassic World
tt4881806 2018 Jurassic World: Fallen Kingdom
tt8041270 2022 Jurassic World: Dominion
tt31036941 2025 Jurassic World: Rebirth''')])
saga('matrix','The Matrix','2FBF71',[('The trilogy','''tt0133093 1999 The Matrix
tt0234215 2003 The Matrix Reloaded
tt0242653 2003 The Matrix Revolutions'''),('The return','tt10838180 2021 The Matrix Resurrections')])
saga('mad-max','Mad Max','C8662C',[('Max Rockatansky','''tt0079501 1979 Mad Max
tt0082694 1981 Mad Max 2: The Road Warrior
tt0089530 1985 Mad Max Beyond Thunderdome'''),('Furiosa','''tt1392190 2015 Mad Max: Fury Road
tt12037194 2024 Furiosa: A Mad Max Saga''')],
[('Max Rockatansky','tt0079501 tt0082694 tt0089530'),('Furiosa','tt12037194 tt1392190')],'tt1392190')
saga('terminator','Terminator','7C8CA3',[('Judgment Day','''tt0088247 1984 The Terminator
tt0103064 1991 Terminator 2: Judgment Day
tt0181852 2003 Terminator 3: Rise of the Machines'''),('The war and after','''tt0438488 2009 Terminator Salvation
tt1340138 2015 Terminator Genisys
tt6450804 2019 Terminator: Dark Fate''')],None,'tt0103064')
saga('alien','Alien','5FA88F',[('Ellen Ripley','''tt0078748 1979 Alien
tt0090605 1986 Aliens
tt0103644 1992 Alien 3
tt0118583 1997 Alien: Resurrection'''),('Before and between','''tt1446714 2012 Prometheus
tt2316204 2017 Alien: Covenant
tt18412256 2024 Alien: Romulus''')],
[('The Engineers','tt1446714 tt2316204'),('Ellen Ripley','tt0078748 tt18412256 tt0090605 tt0103644 tt0118583')])
saga('predator','Predator','8C6B3F',[('The hunt','''tt0093773 1987 Predator
tt0100403 1990 Predator 2
tt1424381 2010 Predators
tt3829266 2018 The Predator'''),('A new hunt','''tt11866324 2022 Prey
tt36463894 2025 Predator: Killer of Killers
tt31227572 2025 Predator: Badlands''')])
saga('apes','Planet of the Apes','6E7F4F',[('The classics','''tt0063442 1968 Planet of the Apes
tt0065462 1970 Beneath the Planet of the Apes
tt0067065 1971 Escape from the Planet of the Apes
tt0068408 1972 Conquest of the Planet of the Apes
tt0069768 1973 Battle for the Planet of the Apes'''),('Caesar','''tt1318514 2011 Rise of the Planet of the Apes
tt2103281 2014 Dawn of the Planet of the Apes
tt3450958 2017 War for the Planet of the Apes
tt11389872 2024 Kingdom of the Planet of the Apes''')],None,'tt2103281')
saga('indiana-jones','Indiana Jones','B5762A',[('Indiana Jones','''tt0082971 1981 Raiders of the Lost Ark
tt0087469 1984 Indiana Jones and the Temple of Doom
tt0097576 1989 Indiana Jones and the Last Crusade
tt0367882 2008 Indiana Jones and the Kingdom of the Crystal Skull
tt1462764 2023 Indiana Jones and the Dial of Destiny''')],
[('Indiana Jones','tt0087469 tt0082971 tt0097576 tt0367882 tt1462764')])
saga('pirates','Pirates of the Caribbean','3E8E9E',[('Jack Sparrow','''tt0325980 2003 Pirates of the Caribbean: The Curse of the Black Pearl
tt0383574 2006 Pirates of the Caribbean: Dead Man's Chest
tt0449088 2007 Pirates of the Caribbean: At World's End'''),('New seas','''tt1298650 2011 Pirates of the Caribbean: On Stranger Tides
tt1790809 2017 Pirates of the Caribbean: Dead Men Tell No Tales''')])
saga('transformers','Transformers','4A7FD0',[('Sam Witwicky','''tt0418279 2007 Transformers
tt1055369 2009 Transformers: Revenge of the Fallen
tt1399103 2011 Transformers: Dark of the Moon'''),('Cade Yeager','''tt2109248 2014 Transformers: Age of Extinction
tt3371366 2017 Transformers: The Last Knight'''),('Back to the start','''tt4701182 2018 Bumblebee
tt5090568 2023 Transformers: Rise of the Beasts''')],
[('The beginning','tt4701182 tt5090568'),('Sam Witwicky','tt0418279 tt1055369 tt1399103'),('Cade Yeager','tt2109248 tt3371366')])
saga('hunger-games','The Hunger Games','D8A23A',[('Katniss Everdeen','''tt1392170 2012 The Hunger Games
tt1951264 2013 The Hunger Games: Catching Fire
tt1951265 2014 The Hunger Games: Mockingjay - Part 1
tt1951266 2015 The Hunger Games: Mockingjay - Part 2'''),('Before Katniss','tt10545296 2023 The Hunger Games: The Ballad of Songbirds & Snakes')],
[('Before Katniss','tt10545296'),('Katniss Everdeen','tt1392170 tt1951264 tt1951265 tt1951266')])
saga('conjuring','The Conjuring','8A4B5C',[('The cases begin','''tt1457767 2013 The Conjuring
tt3322940 2014 Annabelle
tt3065204 2016 The Conjuring 2
tt5140878 2017 Annabelle: Creation
tt5814060 2018 The Nun'''),('The last cases','''tt8350360 2019 Annabelle Comes Home
tt7069210 2021 The Conjuring: The Devil Made Me Do It
tt10160976 2023 The Nun II
tt22898462 2025 The Conjuring: Last Rites''')],
[('The nun and the doll','tt5814060 tt5140878 tt10160976 tt3322940'),('The Warrens','tt1457767 tt8350360 tt3065204 tt7069210 tt22898462')])
saga('westeros','Game of Thrones','8796A8',[('Game of Thrones','\n'.join(f'tt0944947:{i} {y} Game of Thrones' for i,y in zip(range(1,9),(2011,2012,2013,2014,2015,2016,2017,2019)))),
('Before it','''tt11198330:* 2022 House of the Dragon
tt27497448:* 2026 A Knight of the Seven Kingdoms''')],
[('The Targaryens','tt11198330:* tt27497448:*'),('Game of Thrones',' '.join(f'tt0944947:{i}' for i in range(1,9)))])
saga('toy-story','Toy Story','4AA3E0',[('Andy','''tt0114709 1995 Toy Story
tt0120363 1999 Toy Story 2
tt0435761 2010 Toy Story 3'''),('Bonnie','''tt1979376 2019 Toy Story 4
tt29355505 2026 Toy Story 5''')])
saga('shrek','Shrek','86B33C',[('Shrek','''tt0126029 2001 Shrek
tt0298148 2004 Shrek 2
tt0413267 2007 Shrek the Third
tt0892791 2010 Shrek Forever After'''),('Puss in Boots','''tt0448694 2011 Puss in Boots
tt3915174 2022 Puss in Boots: The Last Wish''')])
saga('despicable','Despicable Me','E9C531',[('Gru','''tt1323594 2010 Despicable Me
tt1690953 2013 Despicable Me 2
tt2293640 2015 Minions
tt3469046 2017 Despicable Me 3
tt5113044 2022 Minions: The Rise of Gru
tt7510222 2024 Despicable Me 4''')],
[('The Minions','tt2293640 tt5113044'),('Gru','tt1323594 tt1690953 tt3469046 tt7510222')])
saga('bourne','Jason Bourne','5A7C96',[('Jason Bourne','''tt0258463 2002 The Bourne Identity
tt0372183 2004 The Bourne Supremacy
tt0440963 2007 The Bourne Ultimatum
tt1194173 2012 The Bourne Legacy
tt4196776 2016 Jason Bourne''')])
saga('yellowstone','Yellowstone','A0703C',[('The Duttons','''tt4236770:* 2018 Yellowstone
tt13991232:* 2021 1883
tt18335752:* 2022 1923''')],
[('The Duttons','tt13991232:* tt18335752:* tt4236770:*')])
if os.path.exists('/tmp/ml/links.csv'):
    ml={'tt'+r['imdbId'].zfill(7):r['movieId'] for r in csv.DictReader(open('/tmp/ml/links.csv'))}
    nm={r['movieId']:r['title'] for r in csv.DictReader(open('/tmp/ml/movies.csv',encoding='utf-8'))}
    for s in S:
        for x in s['titles'].values():
            if x['id'] in ml and f"({x['year']})" not in nm[ml[x['id']]]: print('not the same:',x,nm[ml[x['id']]])
print('sagas',len(S),'titles',sum(len(s['titles']) for s in S))
for f in ('launcher/src/main/assets/sagas.json','mobile/assets/sagas/sagas.json'):
    json.dump(S,open(f,'w'),ensure_ascii=False,separators=(',',':'))
