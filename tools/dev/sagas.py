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
G=[None]
def group(n): G[0]=n
def saga(id,name,color,chapters,story=None,pic=None):
    r=[{'name':'Release order','chapters':[{'name':c,'titles':films(l)} for c,l in chapters]}]
    allk=[k for c in r[0]['chapters'] for k in c['titles']]
    if story:
        ch=[{'name':c,'titles':l.split()} for c,l in story]
        ks=[k for c in ch for k in c['titles']]
        assert sorted(ks)==sorted(allk),(id,set(ks)^set(allk),[k for k in ks if ks.count(k)>1])
        r.append({'name':'Story order','chapters':ch})
    assert len(set(allk))==len(allk),id
    S.append({'id':id,'name':name,'group':G[0],'color':color,'picture':pic or allk[0].split(':')[0],'titles':{k:T[k] for k in allk},'routes':r})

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
# ---- 2027-01-01: "agrega todas las que puedas" ------------------------------------------------
def ser(id,rows,name):
    """One series, a stop for each season: rows of (season, year)."""
    return '\n'.join(f'{id}:{i} {y} {name}' for i,y in rows)
group('Superheroes')
saga('marvel-series','Marvel: The Series','B3272D',[('Agents and heroes','''tt2364582:* 2013 Agents of S.H.I.E.L.D.
tt3475734:* 2015 Agent Carter'''),('The Defenders','''tt3322312:* 2015 Daredevil
tt2357547:* 2015 Jessica Jones
tt3322314:* 2016 Luke Cage
tt3322310:* 2017 Iron Fist
tt4230076:* 2017 The Defenders
tt5675620:* 2017 The Punisher'''),('After Endgame','''tt9140560:* 2021 WandaVision
tt9208876:* 2021 The Falcon and the Winter Soldier
tt9140554:* 2021 Loki
tt10168312:* 2021 What If...?
tt10160804:* 2021 Hawkeye
tt10234724:* 2022 Moon Knight
tt10857164:* 2022 Ms. Marvel
tt10857160:* 2022 She-Hulk: Attorney at Law'''),('The newest','''tt13157618:* 2023 Secret Invasion
tt13966962:* 2024 Echo
tt15571732:* 2024 Agatha All Along
tt18923754:* 2025 Daredevil: Born Again
tt13623126:* 2025 Ironheart
tt16027014:* 2025 Marvel Zombies''')],None,'tt3322312')
saga('spider-man','Spider-Man','C8202F',[('Tobey Maguire','''tt0145487 2002 Spider-Man
tt0316654 2004 Spider-Man 2
tt0413300 2007 Spider-Man 3'''),('Andrew Garfield','''tt0948470 2012 The Amazing Spider-Man
tt1872181 2014 The Amazing Spider-Man 2'''),('Tom Holland','''tt2250912 2017 Spider-Man: Homecoming
tt6320628 2019 Spider-Man: Far from Home
tt10872600 2021 Spider-Man: No Way Home
tt22084616 2026 Spider-Man: Brand New Day'''),('The Spider-Verse','''tt4633694 2018 Spider-Man: Into the Spider-Verse
tt9362722 2023 Spider-Man: Across the Spider-Verse'''),('His enemies','''tt1270797 2018 Venom
tt7097896 2021 Venom: Let There Be Carnage
tt5108870 2022 Morbius
tt11057302 2024 Madame Web
tt16366836 2024 Venom: The Last Dance
tt8790086 2024 Kraven the Hunter''')],None,'tt10872600')
saga('batman','Batman','4B5563',[('The first ones','''tt0060153 1966 Batman: The Movie
tt0096895 1989 Batman
tt0103776 1992 Batman Returns
tt0112462 1995 Batman Forever
tt0118688 1997 Batman & Robin'''),('The Dark Knight','''tt0372784 2005 Batman Begins
tt0468569 2008 The Dark Knight
tt1345836 2012 The Dark Knight Rises'''),('Joker','''tt7286456 2019 Joker
tt11315808 2024 Joker: Folie a Deux'''),('The Batman','''tt1877830 2022 The Batman
tt15435876:* 2024 The Penguin''')],None,'tt0468569')
saga('superman','Superman','2F6FD0',[('Christopher Reeve','''tt0078346 1978 Superman
tt0081573 1980 Superman II
tt0086393 1983 Superman III
tt0094074 1987 Superman IV: The Quest for Peace
tt0348150 2006 Superman Returns'''),('Henry Cavill','''tt0770828 2013 Man of Steel
tt2975590 2016 Batman v Superman: Dawn of Justice'''),('A new Superman','tt5950044 2025 Superman')],None,'tt5950044')
saga('dceu','DC Extended Universe','2D5B9A',[('The Justice League','''tt0770828 2013 Man of Steel
tt2975590 2016 Batman v Superman: Dawn of Justice
tt1386697 2016 Suicide Squad
tt0451279 2017 Wonder Woman
tt0974015 2017 Justice League
tt1477834 2018 Aquaman'''),('The others','''tt0448115 2019 Shazam!
tt7713068 2020 Birds of Prey
tt7126948 2020 Wonder Woman 1984
tt12361974 2021 Zack Snyder's Justice League
tt6334354 2021 The Suicide Squad
tt13146488:1 2022 Peacemaker'''),('The end','''tt6443346 2022 Black Adam
tt10151854 2023 Shazam! Fury of the Gods
tt0439572 2023 The Flash
tt9362930 2023 Blue Beetle
tt9663764 2023 Aquaman and the Lost Kingdom''')],None,'tt0770828')
saga('dcu','DC Universe','3C7FE8',[('Gods and Monsters','''tt26545355:* 2024 Creature Commandos
tt5950044 2025 Superman
tt13146488:2 2025 Peacemaker
tt8814476 2026 Supergirl''')],None,'tt5950044')
saga('arrowverse','Arrowverse','3F8F5A',[('The heroes','''tt2193021:* 2012 Arrow
tt3107288:* 2014 The Flash
tt4016454:* 2015 Supergirl
tt4532368:* 2016 DC's Legends of Tomorrow
tt8712204:* 2019 Batwoman''')])
saga('blade','Blade','8E1F2B',[('Blade','''tt0120611 1998 Blade
tt0187738 2002 Blade II
tt0359013 2004 Blade: Trinity''')])
saga('fantastic-four','Fantastic Four','3B82C4',[('The first ones','''tt0120667 2005 Fantastic Four
tt0486576 2007 Fantastic Four: Rise of the Silver Surfer
tt1502712 2015 Fantastic Four'''),('The new ones','tt10676052 2025 The Fantastic Four: First Steps')])
saga('the-boys','The Boys','A3222A',[('Supes','''tt1190634:* 2019 The Boys
tt13159924:* 2023 Gen V''')])
saga('hellboy','Hellboy','B23A2A',[('Hellboy','''tt0167190 2004 Hellboy
tt0411477 2008 Hellboy II: The Golden Army''')])
saga('kick-ass','Kick-Ass','3FA34D',[('Kick-Ass','''tt1250777 2010 Kick-Ass
tt1650554 2013 Kick-Ass 2''')])
saga('ninja-turtles','Teenage Mutant Ninja Turtles','4C9A3A',[('The classics','''tt0100758 1990 Teenage Mutant Ninja Turtles
tt0103060 1991 Teenage Mutant Ninja Turtles II: The Secret of the Ooze
tt0108308 1993 Teenage Mutant Ninja Turtles III'''),('The new ones','''tt1291150 2014 Teenage Mutant Ninja Turtles
tt3949660 2016 Teenage Mutant Ninja Turtles: Out of the Shadows''')],None,'tt1291150')

group('Action')
saga('james-bond','James Bond','A98B4D',[('Sean Connery','''tt0055928 1962 Dr. No
tt0057076 1963 From Russia with Love
tt0058150 1964 Goldfinger
tt0059800 1965 Thunderball
tt0062512 1967 You Only Live Twice
tt0064757 1969 On Her Majesty's Secret Service
tt0066995 1971 Diamonds Are Forever'''),('Roger Moore','''tt0070328 1973 Live and Let Die
tt0071807 1974 The Man with the Golden Gun
tt0076752 1977 The Spy Who Loved Me
tt0079574 1979 Moonraker
tt0082398 1981 For Your Eyes Only
tt0086034 1983 Octopussy
tt0090264 1985 A View to a Kill'''),('Timothy Dalton','''tt0093428 1987 The Living Daylights
tt0097742 1989 Licence to Kill'''),('Pierce Brosnan','''tt0113189 1995 GoldenEye
tt0120347 1997 Tomorrow Never Dies
tt0143145 1999 The World Is Not Enough
tt0246460 2002 Die Another Day'''),('Daniel Craig','''tt0381061 2006 Casino Royale
tt0830515 2008 Quantum of Solace
tt1074638 2012 Skyfall
tt2379713 2015 Spectre
tt2382320 2021 No Time to Die''')],None,'tt1074638')
saga('die-hard','Die Hard','C2552D',[('John McClane','''tt0095016 1988 Die Hard
tt0099423 1990 Die Hard 2
tt0112864 1995 Die Hard with a Vengeance
tt0337978 2007 Live Free or Die Hard
tt1606378 2013 A Good Day to Die Hard''')])
saga('rambo','Rambo','7A5A36',[('John Rambo','''tt0083944 1982 First Blood
tt0089880 1985 Rambo: First Blood Part II
tt0095956 1988 Rambo III
tt0462499 2008 Rambo
tt1206885 2019 Rambo: Last Blood''')])
saga('lethal-weapon','Lethal Weapon','B0662E',[('Riggs and Murtaugh','''tt0093409 1987 Lethal Weapon
tt0097733 1989 Lethal Weapon 2
tt0104714 1992 Lethal Weapon 3
tt0122151 1998 Lethal Weapon 4''')])
saga('bad-boys','Bad Boys','1FA2B8',[('Mike and Marcus','''tt0112442 1995 Bad Boys
tt0172156 2003 Bad Boys II
tt1502397 2020 Bad Boys for Life
tt4919268 2024 Bad Boys: Ride or Die''')])
saga('beverly-hills-cop','Beverly Hills Cop','3C78B4',[('Axel Foley','''tt0086960 1984 Beverly Hills Cop
tt0092644 1987 Beverly Hills Cop II
tt0109254 1994 Beverly Hills Cop III
tt3083016 2024 Beverly Hills Cop: Axel F''')])
saga('rush-hour','Rush Hour','C7922B',[('Lee and Carter','''tt0120812 1998 Rush Hour
tt0266915 2001 Rush Hour 2
tt0293564 2007 Rush Hour 3''')])
saga('top-gun','Top Gun','C97B2E',[('Maverick','''tt0092099 1986 Top Gun
tt1745960 2022 Top Gun: Maverick''')],None,'tt1745960')
saga('taken','Taken','4F6B82',[('Bryan Mills','''tt0936501 2008 Taken
tt1397280 2012 Taken 2
tt2446042 2014 Taken 3''')])
saga('equalizer','The Equalizer','56626E',[('Robert McCall','''tt0455944 2014 The Equalizer
tt3766354 2018 The Equalizer 2
tt17024450 2023 The Equalizer 3''')])
saga('expendables','The Expendables','8B6B3A',[('The team','''tt1320253 2010 The Expendables
tt1764651 2012 The Expendables 2
tt2333784 2014 The Expendables 3
tt3291150 2023 Expend4bles''')])
saga('kingsman','Kingsman','B58A3C',[('Kingsman','''tt2802144 2014 Kingsman: The Secret Service
tt4649466 2017 Kingsman: The Golden Circle
tt6856242 2021 The King's Man''')],[('How it began','tt6856242'),('Eggsy','tt2802144 tt4649466')])
saga('has-fallen','Has Fallen','5B6F8F',[('Mike Banning','''tt2302755 2013 Olympus Has Fallen
tt3300542 2016 London Has Fallen
tt6189022 2019 Angel Has Fallen''')])
saga('transporter','The Transporter','64748B',[('Frank Martin','''tt0293662 2002 The Transporter
tt0388482 2005 Transporter 2
tt1129442 2008 Transporter 3
tt2938956 2015 The Transporter Refueled''')])
saga('jack-reacher','Jack Reacher','7C6A55',[('Tom Cruise','''tt0790724 2012 Jack Reacher
tt3393786 2016 Jack Reacher: Never Go Back'''),('The series','tt9288030:* 2022 Reacher')],None,'tt9288030')
saga('jack-ryan','Jack Ryan','43617F',[('Jack Ryan','''tt0099810 1990 The Hunt for Red October
tt0105112 1992 Patriot Games
tt0109444 1994 Clear and Present Danger
tt0164184 2002 The Sum of All Fears
tt1205537 2014 Jack Ryan: Shadow Recruit''')])
saga('sicario','Sicario','A07B3E',[('Sicario','''tt3397884 2015 Sicario
tt5052474 2018 Sicario: Day of the Soldado''')])
saga('kill-bill','Kill Bill','E0B81F',[('The Bride','''tt0266697 2003 Kill Bill: Vol. 1
tt0378194 2004 Kill Bill: Vol. 2''')])
saga('mexico-trilogy','El Mariachi','B8632A',[('El Mariachi','''tt0104815 1992 El Mariachi
tt0112851 1995 Desperado
tt0285823 2003 Once Upon a Time in Mexico''')],None,'tt0112851')
saga('machete','Machete','9C3B26',[('Machete','''tt0985694 2010 Machete
tt2002718 2013 Machete Kills''')])
saga('crank','Crank','C4412D',[('Chev Chelios','''tt0479884 2006 Crank
tt1121931 2009 Crank: High Voltage''')])
saga('ip-man','Ip Man','7D6548',[('Ip Man','''tt1220719 2008 Ip Man
tt1386932 2010 Ip Man 2
tt2888046 2015 Ip Man 3
tt2076298 2019 Ip Man 4: The Finale''')])
saga('karate-kid','The Karate Kid','C2453A',[('Daniel and Miyagi','''tt0087538 1984 The Karate Kid
tt0091326 1986 The Karate Kid Part II
tt0097647 1989 The Karate Kid Part III
tt0110657 1994 The Next Karate Kid'''),('The new ones','''tt1155076 2010 The Karate Kid
tt7221388:* 2018 Cobra Kai
tt1674782 2025 Karate Kid: Legends''')],None,'tt7221388')
saga('robocop','RoboCop','6B7785',[('RoboCop','''tt0093870 1987 RoboCop
tt0100502 1990 RoboCop 2
tt0107978 1993 RoboCop 3
tt1234721 2014 RoboCop''')])
saga('dirty-harry','Dirty Harry','70604A',[('Harry Callahan','''tt0066999 1971 Dirty Harry
tt0070355 1973 Magnum Force
tt0086383 1983 Sudden Impact
tt0094963 1988 The Dead Pool''')])
saga('gi-joe','G.I. Joe','4E7046',[('G.I. Joe','''tt1046173 2009 G.I. Joe: The Rise of Cobra
tt1583421 2013 G.I. Joe: Retaliation''')])
saga('three-hundred','300','8A3A2A',[('Sparta','''tt0416449 2006 300
tt1253863 2014 300: Rise of an Empire''')])
saga('gladiator','Gladiator','A7793B',[('Rome','''tt0172495 2000 Gladiator
tt9218128 2024 Gladiator II''')])
saga('tomb-raider','Tomb Raider','8C7443',[('Lara Croft','''tt0146316 2001 Lara Croft: Tomb Raider
tt0325703 2003 Lara Croft: Tomb Raider - The Cradle of Life''')])
saga('sherlock-holmes','Sherlock Holmes','6F5A43',[('Sherlock Holmes','''tt0988045 2009 Sherlock Holmes
tt1515091 2011 Sherlock Holmes: A Game of Shadows''')])
saga('national-treasure','National Treasure','A58540',[('Ben Gates','''tt0368891 2004 National Treasure
tt0465234 2007 National Treasure: Book of Secrets''')])
saga('oceans',"Ocean's",'B79A3D',[("Danny Ocean",'''tt0240772 2001 Ocean's Eleven
tt0349903 2004 Ocean's Twelve
tt0496806 2007 Ocean's Thirteen''')])
saga('now-you-see-me','Now You See Me','4A5FA5',[('The Horsemen','''tt1670345 2013 Now You See Me
tt3110958 2016 Now You See Me 2
tt4712810 2025 Now You See Me: Now You Don't''')])
saga('knives-out','Knives Out','8D6A3F',[('Benoit Blanc','''tt8946378 2019 Knives Out
tt11564570 2022 Glass Onion
tt14364480 2025 Wake Up Dead Man''')])
saga('godfather','The Godfather','7B5B2E',[('The Corleones','''tt0068646 1972 The Godfather
tt0071562 1974 The Godfather Part II
tt0099674 1990 The Godfather Part III''')])
saga('robert-langdon','The Da Vinci Code','8B5E3C',[('Robert Langdon','''tt0382625 2006 The Da Vinci Code
tt0808151 2009 Angels & Demons''')])
saga('millennium','The Girl with the Dragon Tattoo','5D6A73',[('Lisbeth Salander','''tt1132620 2009 The Girl with the Dragon Tattoo
tt1216487 2009 The Girl Who Played with Fire
tt1343097 2009 The Girl Who Kicked the Hornet's Nest''')])

group('Sci-fi and fantasy')
saga('star-trek','Star Trek','3A6EA5',[('Captain Kirk','''tt0060028:* 1966 Star Trek
tt0079945 1979 Star Trek: The Motion Picture
tt0084726 1982 Star Trek II: The Wrath of Khan
tt0088170 1984 Star Trek III: The Search for Spock
tt0092007 1986 Star Trek IV: The Voyage Home
tt0098382 1989 Star Trek V: The Final Frontier
tt0102975 1991 Star Trek VI: The Undiscovered Country'''),('The next generation','''tt0092455:* 1987 Star Trek: The Next Generation
tt0106145:* 1993 Star Trek: Deep Space Nine
tt0111280 1994 Star Trek: Generations
tt0112178:* 1995 Star Trek: Voyager
tt0117731 1996 Star Trek: First Contact
tt0120844 1998 Star Trek: Insurrection
tt0244365:* 2001 Star Trek: Enterprise
tt0253754 2002 Star Trek: Nemesis'''),('The new crew','''tt0796366 2009 Star Trek
tt1408101 2013 Star Trek Into Darkness
tt2660888 2016 Star Trek Beyond'''),('The new series','''tt5171438:* 2017 Star Trek: Discovery
tt8806524:* 2020 Star Trek: Picard
tt9184820:* 2020 Star Trek: Lower Decks
tt9795876:* 2021 Star Trek: Prodigy
tt12327578:* 2022 Star Trek: Strange New Worlds
tt8622160:* 2026 Star Trek: Starfleet Academy''')],None,'tt0796366')
saga('avatar','Avatar','2C8FC9',[('Pandora','''tt0499549 2009 Avatar
tt1630029 2022 Avatar: The Way of Water
tt1757678 2025 Avatar: Fire and Ash''')])
saga('dune','Dune','C98A4B',[('Paul Atreides','''tt1160419 2021 Dune
tt15239678 2024 Dune: Part Two
tt31378509 2026 Dune: Part Three''')])
saga('back-to-the-future','Back to the Future','E07B2A',[('Marty and Doc','''tt0088763 1985 Back to the Future
tt0096874 1989 Back to the Future Part II
tt0099088 1990 Back to the Future Part III''')])
saga('monsterverse','Godzilla and Kong','3E8C86',[('MonsterVerse','''tt0831387 2014 Godzilla
tt3731562 2017 Kong: Skull Island
tt3741700 2019 Godzilla: King of the Monsters
tt5034838 2021 Godzilla vs. Kong
tt17220216:* 2023 Monarch: Legacy of Monsters
tt14539740 2024 Godzilla x Kong: The New Empire''')],[('Kong','tt3731562'),('Godzilla','tt0831387 tt17220216:* tt3741700'),('The two','tt5034838 tt14539740')],'tt5034838')
saga('ghostbusters','Ghostbusters','5FA04E',[('The first team','''tt0087332 1984 Ghostbusters
tt0097428 1989 Ghostbusters II'''),('The Spenglers','''tt4513678 2021 Ghostbusters: Afterlife
tt21235248 2024 Ghostbusters: Frozen Empire''')])
saga('men-in-black','Men in Black','5C6B7A',[('J and K','''tt0119654 1997 Men in Black
tt0120912 2002 Men in Black II
tt1409024 2012 Men in Black 3'''),('New agents','tt2283336 2019 Men in Black: International')])
saga('blade-runner','Blade Runner','C46A2F',[('Replicants','''tt0083658 1982 Blade Runner
tt1856101 2017 Blade Runner 2049''')],None,'tt1856101')
saga('tron','Tron','1FB5D6',[('The Grid','''tt0084827 1982 Tron
tt1104001 2010 Tron: Legacy
tt6604188 2025 Tron: Ares''')],None,'tt1104001')
saga('riddick','Riddick','6A5A86',[('Riddick','''tt0134847 2000 Pitch Black
tt0296572 2004 The Chronicles of Riddick
tt1411250 2013 Riddick''')])
saga('cloverfield','Cloverfield','4F7F73',[('Cloverfield','''tt1060277 2008 Cloverfield
tt1179933 2016 10 Cloverfield Lane''')])
saga('narnia','The Chronicles of Narnia','8FA9BF',[('The Pevensies','''tt0363771 2005 The Chronicles of Narnia: The Lion, the Witch and the Wardrobe
tt0499448 2008 The Chronicles of Narnia: Prince Caspian
tt0980970 2010 The Chronicles of Narnia: The Voyage of the Dawn Treader''')])
saga('twilight','Twilight','7A3B46',[('Bella and Edward','''tt1099212 2008 Twilight
tt1259571 2009 The Twilight Saga: New Moon
tt1325004 2010 The Twilight Saga: Eclipse
tt1324999 2011 The Twilight Saga: Breaking Dawn - Part 1
tt1673434 2012 The Twilight Saga: Breaking Dawn - Part 2''')])
saga('divergent','Divergent','C25A32',[('Tris','''tt1840309 2014 Divergent
tt2908446 2015 Insurgent
tt3410834 2016 Allegiant''')])
saga('maze-runner','Maze Runner','5E7F4A',[('Thomas','''tt1790864 2014 The Maze Runner
tt4046784 2015 Maze Runner: The Scorch Trials
tt4500922 2018 Maze Runner: The Death Cure''')])
saga('percy-jackson','Percy Jackson','2F84A8',[('The films','''tt0814255 2010 Percy Jackson & the Olympians: The Lightning Thief
tt1854564 2013 Percy Jackson: Sea of Monsters''')])
saga('the-mummy','The Mummy','C09445',[("Rick O'Connell",'''tt0120616 1999 The Mummy
tt0209163 2001 The Mummy Returns
tt0859163 2008 The Mummy: Tomb of the Dragon Emperor'''),('The Scorpion King','tt0277296 2002 The Scorpion King')],[('The Scorpion King','tt0277296'),("Rick O'Connell",'tt0120616 tt0209163 tt0859163')])
saga('titans','Clash of the Titans','7E8A96',[('Perseus','''tt0800320 2010 Clash of the Titans
tt1646987 2012 Wrath of the Titans''')])
saga('maleficent','Maleficent','5B7A3C',[('Maleficent','''tt1587310 2014 Maleficent
tt4777008 2019 Maleficent: Mistress of Evil''')])
saga('wicked','Wicked','3E9B57',[('Elphaba and Glinda','''tt1262426 2024 Wicked
tt19847976 2025 Wicked: For Good''')])
saga('huntsman','Snow White and the Huntsman','7D8B9C',[('The Huntsman','''tt1735898 2012 Snow White and the Huntsman
tt2381991 2016 The Huntsman: Winter's War''')])
saga('jumanji','Jumanji','4E8B3C',[('The board game','tt0113497 1995 Jumanji'),('The video game','''tt2283362 2017 Jumanji: Welcome to the Jungle
tt7975244 2019 Jumanji: The Next Level''')],None,'tt2283362')
saga('beetlejuice','Beetlejuice','6FAE3A',[('Beetlejuice','''tt0094721 1988 Beetlejuice
tt2049403 2024 Beetlejuice Beetlejuice''')],None,'tt2049403')
saga('highlander','Highlander','5F7A8C',[('Connor MacLeod','''tt0091203 1986 Highlander
tt0102034 1991 Highlander II: The Quickening
tt0110027 1994 Highlander III: The Sorcerer
tt0144964 2000 Highlander: Endgame''')])
saga('conan','Conan','8C6239',[('Conan','''tt0082198 1982 Conan the Barbarian
tt0087078 1984 Conan the Destroyer''')])

group('Horror')
saga('halloween','Halloween','D9701E',[('Michael Myers','''tt0077651 1978 Halloween
tt0082495 1981 Halloween II
tt0085636 1982 Halloween III: Season of the Witch
tt0095271 1988 Halloween 4: The Return of Michael Myers
tt0097474 1989 Halloween 5: The Revenge of Michael Myers
tt0113253 1995 Halloween: The Curse of Michael Myers
tt0120694 1998 Halloween H20: 20 Years Later
tt0220506 2002 Halloween: Resurrection'''),('Rob Zombie','''tt0373883 2007 Halloween
tt1311067 2009 Halloween II'''),('Laurie comes back','''tt1502407 2018 Halloween
tt10665338 2021 Halloween Kills
tt10665342 2022 Halloween Ends''')],None,'tt1502407')
saga('friday-13','Friday the 13th','8F2B2B',[('Camp Crystal Lake','''tt0080761 1980 Friday the 13th
tt0082418 1981 Friday the 13th Part 2
tt0083972 1982 Friday the 13th Part III
tt0087298 1984 Friday the 13th: The Final Chapter
tt0089173 1985 Friday the 13th: A New Beginning
tt0091080 1986 Friday the 13th Part VI: Jason Lives
tt0095179 1988 Friday the 13th Part VII: The New Blood
tt0097388 1989 Friday the 13th Part VIII: Jason Takes Manhattan'''),('Jason','''tt0107254 1993 Jason Goes to Hell: The Final Friday
tt0211443 2001 Jason X
tt0329101 2003 Freddy vs. Jason
tt0758746 2009 Friday the 13th''')])
saga('elm-street','A Nightmare on Elm Street','B5402F',[('Freddy Krueger','''tt0087800 1984 A Nightmare on Elm Street
tt0089686 1985 A Nightmare on Elm Street 2: Freddy's Revenge
tt0093629 1987 A Nightmare on Elm Street 3: Dream Warriors
tt0095742 1988 A Nightmare on Elm Street 4: The Dream Master
tt0097981 1989 A Nightmare on Elm Street 5: The Dream Child
tt0101917 1991 Freddy's Dead: The Final Nightmare'''),('The last ones','''tt0111686 1994 New Nightmare
tt0329101 2003 Freddy vs. Jason
tt1179056 2010 A Nightmare on Elm Street''')])
saga('scream','Scream','6E7681',[('Sidney Prescott','''tt0117571 1996 Scream
tt0120082 1997 Scream 2
tt0134084 2000 Scream 3
tt1262416 2011 Scream 4'''),('The new ones','''tt11245972 2022 Scream
tt17663992 2023 Scream VI
tt27047903 2026 Scream 7''')],None,'tt11245972')
saga('saw','Saw','7B8B4A',[('Jigsaw','''tt0387564 2004 Saw
tt0432348 2005 Saw II
tt0489270 2006 Saw III
tt0890870 2007 Saw IV
tt1132626 2008 Saw V
tt1233227 2009 Saw VI
tt1477076 2010 Saw 3D'''),('After','''tt3348730 2017 Jigsaw
tt10342730 2021 Spiral
tt21807222 2023 Saw X''')],[('Jigsaw','tt0387564 tt21807222 tt0432348 tt0489270 tt0890870 tt1132626 tt1233227 tt1477076'),('After','tt3348730 tt10342730')])
saga('final-destination','Final Destination','4C6D8C',[("Death's list",'''tt0195714 2000 Final Destination
tt0309593 2003 Final Destination 2
tt0414982 2006 Final Destination 3
tt1144884 2009 The Final Destination
tt1622979 2011 Final Destination 5
tt9619824 2025 Final Destination: Bloodlines''')],None,'tt9619824')
saga('insidious','Insidious','A3323B',[('The Further','''tt1591095 2010 Insidious
tt2226417 2013 Insidious: Chapter 2
tt3195644 2015 Insidious: Chapter 3
tt5726086 2018 Insidious: The Last Key
tt13405778 2023 Insidious: The Red Door
tt32393988 2026 Insidious: Out of the Further''')])
saga('purge','The Purge','A03030',[('The Purge','''tt2184339 2013 The Purge
tt2975578 2014 The Purge: Anarchy
tt4094724 2016 The Purge: Election Year
tt6133466 2018 The First Purge
tt10327252 2021 The Forever Purge''')],[('The Purge','tt6133466 tt2184339 tt2975578 tt4094724 tt10327252')])
saga('quiet-place','A Quiet Place','6C7A55',[('The Abbotts','''tt6644200 2018 A Quiet Place
tt8332922 2020 A Quiet Place Part II'''),('How it began','tt13433802 2024 A Quiet Place: Day One')],[('How it began','tt13433802'),('The Abbotts','tt6644200 tt8332922')])
saga('paranormal-activity','Paranormal Activity','5A6572',[('The recordings','''tt1179904 2007 Paranormal Activity
tt1536044 2010 Paranormal Activity 2
tt1778304 2011 Paranormal Activity 3
tt2109184 2012 Paranormal Activity 4
tt2473682 2014 Paranormal Activity: The Marked Ones
tt2473510 2015 Paranormal Activity: The Ghost Dimension''')])
saga('evil-dead','Evil Dead','8E3A24',[('Ash','''tt0083907 1981 The Evil Dead
tt0092991 1987 Evil Dead II
tt0106308 1992 Army of Darkness'''),('The new ones','''tt1288558 2013 Evil Dead
tt13345606 2023 Evil Dead Rise''')],None,'tt13345606')
saga('it','It','B5342E',[('Pennywise','''tt1396484 2017 It
tt7349950 2019 It Chapter Two
tt19244304:* 2025 It: Welcome to Derry''')])
saga('smile','Smile','C04A4A',[('Smile','''tt15474916 2022 Smile
tt29268110 2024 Smile 2''')])
saga('m3gan','M3GAN','B07A9A',[('M3GAN','''tt8760708 2022 M3GAN
tt26342662 2025 M3GAN 2.0''')])
saga('terrifier','Terrifier','8B2F2F',[('Art the Clown','''tt4281724 2016 Terrifier
tt10403420 2022 Terrifier 2
tt27911000 2024 Terrifier 3''')])
saga('chucky','Chucky','C25B2C',[('Chucky','''tt0094862 1988 Child's Play
tt0099253 1990 Child's Play 2
tt0103956 1991 Child's Play 3
tt0144120 1998 Bride of Chucky
tt0387575 2004 Seed of Chucky''')])
saga('resident-evil','Resident Evil','A32A2A',[('Alice','''tt0120804 2002 Resident Evil
tt0318627 2004 Resident Evil: Apocalypse
tt0432021 2007 Resident Evil: Extinction
tt1220634 2010 Resident Evil: Afterlife
tt1855325 2012 Resident Evil: Retribution
tt2592614 2016 Resident Evil: The Final Chapter''')])
saga('underworld','Underworld','3F5F8F',[('Selene','''tt0320691 2003 Underworld
tt0401855 2006 Underworld: Evolution
tt0834001 2009 Underworld: Rise of the Lycans
tt1496025 2012 Underworld: Awakening
tt3717252 2016 Underworld: Blood Wars''')],[('How it began','tt0834001'),('Selene','tt0320691 tt0401855 tt1496025 tt3717252')])
saga('28-days','28 Days Later','A8442A',[('The infected','''tt0289043 2002 28 Days Later
tt0463854 2007 28 Weeks Later
tt10548174 2025 28 Years Later
tt32141377 2026 28 Years Later: The Bone Temple''')],None,'tt10548174')
saga('exorcist','The Exorcist','5E6B5A',[('The possession','''tt0070047 1973 The Exorcist
tt0076009 1977 Exorcist II: The Heretic
tt0099528 1990 The Exorcist III
tt12921446 2023 The Exorcist: Believer''')])
saga('omen','The Omen','6B4A4A',[('Damien','''tt0075005 1976 The Omen
tt0077394 1978 Damien: Omen II
tt0082377 1981 The Final Conflict'''),('How it began','tt5672290 2024 The First Omen')],[('How it began','tt5672290'),('Damien','tt0075005 tt0077394 tt0082377')])
saga('hannibal','Hannibal Lecter','7A2E2E',[('Hannibal Lecter','''tt0102926 1991 The Silence of the Lambs
tt0212985 2001 Hannibal
tt0289765 2002 Red Dragon
tt0367959 2007 Hannibal Rising''')],[('Hannibal Lecter','tt0367959 tt0289765 tt0102926 tt0212985')])
saga('jaws','Jaws','2E7C9E',[('The shark','''tt0073195 1975 Jaws
tt0077766 1978 Jaws 2
tt0085750 1983 Jaws 3-D
tt0093300 1987 Jaws: The Revenge''')])
saga('poltergeist','Poltergeist','57738F',[('The Freelings','''tt0084516 1982 Poltergeist
tt0091778 1986 Poltergeist II: The Other Side
tt0095889 1988 Poltergeist III''')])
saga('the-ring','The Ring','4D6A66',[('Samara','''tt0298130 2002 The Ring
tt0377109 2005 The Ring Two''')])
saga('the-grudge','The Grudge','5A5F6B',[('The curse','''tt0391198 2004 The Grudge
tt0433386 2006 The Grudge 2
tt1053859 2009 The Grudge 3''')])
saga('texas-chainsaw','The Texas Chainsaw Massacre','8A6A3A',[('Leatherface','''tt0072271 1974 The Texas Chainsaw Massacre
tt0092076 1986 The Texas Chainsaw Massacre 2
tt0099994 1990 Leatherface: Texas Chainsaw Massacre III'''),('The new ones','''tt0324216 2003 The Texas Chainsaw Massacre
tt0420294 2006 The Texas Chainsaw Massacre: The Beginning''')],None,'tt0324216')
saga('hostel','Hostel','7C4B3A',[('Hostel','''tt0450278 2005 Hostel
tt0498353 2007 Hostel: Part II
tt1255916 2011 Hostel: Part III''')])
saga('gremlins','Gremlins','4F8C4A',[('Gizmo','''tt0087363 1984 Gremlins
tt0099700 1990 Gremlins 2: The New Batch''')])
saga('tremors','Tremors','A4713A',[('Perfection','''tt0100814 1990 Tremors
tt0114720 1996 Tremors II: Aftershocks
tt0259685 2001 Tremors 3: Back to Perfection''')])
saga('zombieland','Zombieland','9A7B2F',[('Zombieland','''tt1156398 2009 Zombieland
tt1560220 2019 Zombieland: Double Tap''')])

group('Family')
saga('frozen','Frozen','5AA9DD',[('Anna and Elsa','''tt2294629 2013 Frozen
tt4520988 2019 Frozen II''')])
saga('moana','Moana','1E9CB0',[('Moana','''tt3521164 2016 Moana
tt13622970 2024 Moana 2''')])
saga('inside-out','Inside Out','8E5FC2',[("Riley's mind",'''tt2096673 2015 Inside Out
tt22022452 2024 Inside Out 2''')])
saga('incredibles','The Incredibles','D6432F',[('The Parrs','''tt0317705 2004 The Incredibles
tt3606756 2018 Incredibles 2''')])
saga('finding-nemo','Finding Nemo','F07F2B',[('Nemo and Dory','''tt0266543 2003 Finding Nemo
tt2277860 2016 Finding Dory''')])
saga('monsters-inc','Monsters, Inc.','4DA7A0',[('Mike and Sulley','''tt0198781 2001 Monsters, Inc.
tt1453405 2013 Monsters University''')],[('Mike and Sulley','tt1453405 tt0198781')])
saga('cars','Cars','D2402E',[('Lightning McQueen','''tt0317219 2006 Cars
tt1216475 2011 Cars 2
tt3606752 2017 Cars 3''')])
saga('zootopia','Zootopia','4F93C9',[('Judy and Nick','''tt2948356 2016 Zootopia
tt26443597 2025 Zootopia 2''')])
saga('lion-king','The Lion King','D8912F',[('Simba','''tt0110357 1994 The Lion King
tt0120131 1998 The Lion King II: Simba's Pride''')])
saga('ice-age','Ice Age','6FB3D6',[('The herd','''tt0268380 2002 Ice Age
tt0438097 2006 Ice Age: The Meltdown
tt1080016 2009 Ice Age: Dawn of the Dinosaurs
tt1667889 2012 Ice Age: Continental Drift
tt3416828 2016 Ice Age: Collision Course''')])
saga('madagascar','Madagascar','3F9F5C',[('The four friends','''tt0351283 2005 Madagascar
tt0479952 2008 Madagascar: Escape 2 Africa
tt1277953 2012 Madagascar 3: Europe's Most Wanted'''),('The penguins','tt1911658 2014 Penguins of Madagascar')])
saga('kung-fu-panda','Kung Fu Panda','D98A2B',[('Po','''tt0441773 2008 Kung Fu Panda
tt1302011 2011 Kung Fu Panda 2
tt2267968 2016 Kung Fu Panda 3
tt21692408 2024 Kung Fu Panda 4''')])
saga('how-to-train-your-dragon','How to Train Your Dragon','3F7FA8',[('Hiccup and Toothless','''tt0892769 2010 How to Train Your Dragon
tt1646971 2014 How to Train Your Dragon 2
tt2386490 2019 How to Train Your Dragon: The Hidden World''')])
saga('hotel-transylvania','Hotel Transylvania','7A4FA0',[('Dracula','''tt0837562 2012 Hotel Transylvania
tt2510894 2015 Hotel Transylvania 2
tt5220122 2018 Hotel Transylvania 3: Summer Vacation
tt9848626 2022 Hotel Transylvania: Transformania''')])
saga('sonic','Sonic the Hedgehog','2A6FDB',[('Sonic','''tt3794354 2020 Sonic the Hedgehog
tt12412888 2022 Sonic the Hedgehog 2
tt18259086 2024 Sonic the Hedgehog 3''')])
saga('paddington','Paddington','3A6DB5',[('Paddington','''tt1109624 2014 Paddington
tt4468740 2017 Paddington 2
tt5822536 2024 Paddington in Peru''')])
saga('home-alone','Home Alone','C43A32',[('Kevin','''tt0099785 1990 Home Alone
tt0104431 1992 Home Alone 2: Lost in New York'''),('Others','tt0119303 1997 Home Alone 3')])
saga('night-museum','Night at the Museum','4A62A8',[('Larry Daley','''tt0477347 2006 Night at the Museum
tt1078912 2009 Night at the Museum: Battle of the Smithsonian
tt2692250 2014 Night at the Museum: Secret of the Tomb''')])
saga('spy-kids','Spy Kids','2F9AA8',[('The Cortez family','''tt0227538 2001 Spy Kids
tt0287717 2002 Spy Kids 2: The Island of Lost Dreams
tt0338459 2003 Spy Kids 3-D: Game Over''')])
saga('rio','Rio','2C8FD0',[('Blu and Jewel','''tt1436562 2011 Rio
tt2357291 2014 Rio 2''')])
saga('alvin','Alvin and the Chipmunks','C8512E',[('The Chipmunks','''tt0952640 2007 Alvin and the Chipmunks
tt1231580 2009 Alvin and the Chipmunks: The Squeakquel''')])
saga('smurfs','The Smurfs','3D86D6',[('The Smurfs','''tt0472181 2011 The Smurfs
tt2017020 2013 The Smurfs 2''')])
saga('stuart-little','Stuart Little','B8553A',[('Stuart','''tt0164912 1999 Stuart Little
tt0243585 2002 Stuart Little 2''')])
saga('garfield','Garfield','E58A2A',[('Garfield','''tt0356634 2004 Garfield
tt0455499 2006 Garfield: A Tail of Two Kitties''')])
saga('free-willy','Free Willy','2F86A6',[('Willy','''tt0106965 1993 Free Willy
tt0113114 1995 Free Willy 2: The Adventure Home
tt0119152 1997 Free Willy 3: The Rescue''')])
saga('mighty-ducks','The Mighty Ducks','2F8B78',[('The Ducks','''tt0104868 1992 The Mighty Ducks
tt0109520 1994 D2: The Mighty Ducks
tt0116000 1996 D3: The Mighty Ducks''')])
saga('honey-kids','Honey, I Shrunk the Kids','6A9A3A',[('The Szalinskis','''tt0097523 1989 Honey, I Shrunk the Kids
tt0104437 1992 Honey, I Blew Up the Kid''')])
saga('hocus-pocus','Hocus Pocus','7B4A9C',[('The Sanderson sisters','''tt0107120 1993 Hocus Pocus
tt11909878 2022 Hocus Pocus 2''')])
saga('high-school-musical','High School Musical','C8363C',[('Troy and Gabriella','''tt0475293 2006 High School Musical
tt0810900 2007 High School Musical 2
tt0962726 2008 High School Musical 3: Senior Year''')])
saga('descendants','Descendants','7A3FA0',[('Auradon','''tt3440298 2015 Descendants
tt5117876 2017 Descendants 2
tt8022928 2019 Descendants 3''')])
saga('princess-diaries','The Princess Diaries','C27AA0',[('Mia','''tt0247638 2001 The Princess Diaries
tt0368933 2004 The Princess Diaries 2: Royal Engagement''')])

group('Comedy and romance')
saga('hangover','The Hangover','C98A3A',[('The wolfpack','''tt1119646 2009 The Hangover
tt1411697 2011 The Hangover Part II
tt1951261 2013 The Hangover Part III''')])
saga('american-pie','American Pie','C24F3A',[('Jim and his friends','''tt0163651 1999 American Pie
tt0252866 2001 American Pie 2
tt0328828 2003 American Wedding
tt1605630 2012 American Reunion'''),('The other Stiflers','''tt0436058 2005 American Pie Presents: Band Camp
tt0808146 2006 American Pie Presents: The Naked Mile
tt0974959 2007 American Pie Presents: Beta House
tt1407050 2009 American Pie Presents: The Book of Love''')])
saga('scary-movie','Scary Movie','6B7F8F',[('Scary Movie','''tt0175142 2000 Scary Movie
tt0257106 2001 Scary Movie 2
tt0306047 2003 Scary Movie 3
tt0362120 2006 Scary Movie 4''')])
saga('meet-the-parents','Meet the Parents','5F8A6A',[('The Fockers','''tt0212338 2000 Meet the Parents
tt0290002 2004 Meet the Fockers
tt0970866 2010 Little Fockers''')])
saga('austin-powers','Austin Powers','3F6FC0',[('Austin Powers','''tt0118655 1997 Austin Powers: International Man of Mystery
tt0145660 1999 Austin Powers: The Spy Who Shagged Me
tt0295178 2002 Austin Powers in Goldmember''')])
saga('naked-gun','The Naked Gun','5C7C8A',[('Frank Drebin','''tt0095705 1988 The Naked Gun: From the Files of Police Squad!
tt0102510 1991 The Naked Gun 2 1/2: The Smell of Fear
tt0110622 1994 Naked Gun 33 1/3: The Final Insult''')])
saga('police-academy','Police Academy','3E67A0',[('The academy','''tt0087928 1984 Police Academy
tt0089822 1985 Police Academy 2: Their First Assignment
tt0091777 1986 Police Academy 3: Back in Training
tt0093756 1987 Police Academy 4: Citizens on Patrol
tt0095882 1988 Police Academy 5: Assignment: Miami Beach
tt0098105 1989 Police Academy 6: City Under Siege
tt0110857 1994 Police Academy: Mission to Moscow''')])
saga('ace-ventura','Ace Ventura','C9A02B',[('Ace Ventura','''tt0109040 1994 Ace Ventura: Pet Detective
tt0112281 1995 Ace Ventura: When Nature Calls''')])
saga('dumb-and-dumber','Dumb and Dumber','E08A35',[('Harry and Lloyd','''tt0109686 1994 Dumb and Dumber
tt2096672 2014 Dumb and Dumber To''')])
saga('jump-street','21 Jump Street','3F7A9A',[('Schmidt and Jenko','''tt1232829 2012 21 Jump Street
tt2294449 2014 22 Jump Street''')])
saga('ted','Ted','A8743F',[('Ted','''tt1637725 2012 Ted
tt2637276 2015 Ted 2''')])
saga('bill-and-ted','Bill & Ted','6A5FB5',[('Bill and Ted','''tt0096928 1989 Bill & Ted's Excellent Adventure
tt0101452 1991 Bill & Ted's Bogus Journey
tt1086064 2020 Bill & Ted Face the Music''')])
saga('friday','Friday','4F8F5A',[('Craig','''tt0113118 1995 Friday
tt0195945 2000 Next Friday
tt0293815 2002 Friday After Next''')])
saga('big-momma',"Big Momma's House",'B5609A',[('Big Momma','''tt0208003 2000 Big Momma's House
tt0421729 2006 Big Momma's House 2
tt1464174 2011 Big Mommas: Like Father, Like Son''')])
saga('pitch-perfect','Pitch Perfect','C24A7A',[('The Bellas','''tt1981677 2012 Pitch Perfect
tt2848292 2015 Pitch Perfect 2
tt4765284 2017 Pitch Perfect 3''')])
saga('mamma-mia','Mamma Mia!','2F93C4',[('Donna and Sophie','''tt0795421 2008 Mamma Mia!
tt6911608 2018 Mamma Mia! Here We Go Again''')])
saga('bridget-jones','Bridget Jones','B04A5A',[('Bridget','''tt0243155 2001 Bridget Jones's Diary
tt0317198 2004 Bridget Jones: The Edge of Reason
tt1473832 2016 Bridget Jones's Baby
tt32063050 2025 Bridget Jones: Mad About the Boy''')])
saga('greek-wedding','My Big Fat Greek Wedding','4A86C0',[('The Portokalos','''tt0259446 2002 My Big Fat Greek Wedding
tt3760922 2016 My Big Fat Greek Wedding 2
tt21103300 2023 My Big Fat Greek Wedding 3''')])
saga('before-trilogy','Before Sunrise','C98F5A',[('Jesse and Celine','''tt0112471 1995 Before Sunrise
tt0381681 2004 Before Sunset
tt2209418 2013 Before Midnight''')])
saga('fifty-shades','Fifty Shades','6B7280',[('Ana and Christian','''tt2322441 2015 Fifty Shades of Grey
tt4465564 2017 Fifty Shades Darker
tt4477536 2018 Fifty Shades Freed''')])
saga('sex-and-the-city','Sex and the City','C0567F',[('Carrie Bradshaw','''tt0159206:* 1998 Sex and the City
tt1000774 2008 Sex and the City
tt1261945 2010 Sex and the City 2''')])
saga('legally-blonde','Legally Blonde','E07AA8',[('Elle Woods','''tt0250494 2001 Legally Blonde
tt0333780 2003 Legally Blonde 2: Red, White & Blonde''')])
saga('magic-mike','Magic Mike','8A5A3A',[('Mike','''tt1915581 2012 Magic Mike
tt2268016 2015 Magic Mike XXL''')])
saga('horrible-bosses','Horrible Bosses','B8862F',[('Nick, Kurt and Dale','''tt1499658 2011 Horrible Bosses
tt2170439 2014 Horrible Bosses 2''')])

group('Series')
saga('walking-dead','The Walking Dead','6F7B52',[('The Walking Dead','''tt1520211:* 2010 The Walking Dead
tt3743822:* 2015 Fear the Walking Dead
tt10148174:* 2020 The Walking Dead: World Beyond
tt15669534:* 2022 Tales of the Walking Dead'''),('After','''tt18546730:* 2023 The Walking Dead: Dead City
tt13062500:* 2023 The Walking Dead: Daryl Dixon
tt9859436:* 2024 The Walking Dead: The Ones Who Live''')],[('How it began','tt3743822:*'),('The Walking Dead','tt1520211:* tt15669534:* tt10148174:*'),('After','tt9859436:* tt18546730:* tt13062500:*')])
saga('dexter','Dexter','A32F2F',[('Dexter Morgan','''tt0773262:* 2006 Dexter
tt14164730:* 2021 Dexter: New Blood
tt32252772:* 2024 Dexter: Original Sin
tt33043892:* 2025 Dexter: Resurrection''')],[('How it began','tt32252772:*'),('Dexter Morgan','tt0773262:* tt14164730:* tt33043892:*')])
saga('power','Power','B8902F',[('Power','''tt3281796:* 2014 Power
tt10732104:* 2020 Power Book II: Ghost
tt11761176:* 2021 Power Book III: Raising Kanan
tt11761194:* 2022 Power Book IV: Force''')],[('How it began','tt11761176:*'),('Ghost and Tommy','tt3281796:* tt10732104:* tt11761194:*')])
saga('big-bang','The Big Bang Theory','3F8FC0',[('Sheldon Cooper','''tt0898266:* 2007 The Big Bang Theory
tt6226232:* 2017 Young Sheldon
tt31589662:* 2024 Georgie & Mandy's First Marriage''')],[('Texas','tt6226232:* tt31589662:*'),('Pasadena','tt0898266:*')])
saga('vampire-diaries','The Vampire Diaries','7A2A36',[('Mystic Falls','''tt1405406:* 2009 The Vampire Diaries
tt2632424:* 2013 The Originals
tt8103070:* 2018 Legacies''')])
saga('narcos','Narcos','B5762F',[('Narcos','''tt2707408:* 2015 Narcos
tt8714904:* 2018 Narcos: Mexico''')])
saga('money-heist','La casa de papel','C02A2F',[('The band','''tt6468322:* 2017 Money Heist
tt16288804:* 2023 Berlin''')],[('The band','tt16288804:* tt6468322:*')])
saga('vikings','Vikings','5F7C8F',[('The North','''tt2306299:* 2013 Vikings
tt11311302:* 2022 Vikings: Valhalla''')])
saga('sons-of-anarchy','Sons of Anarchy','6A625A',[('The clubs','''tt1124373:* 2008 Sons of Anarchy
tt5715524:* 2018 Mayans M.C.''')])
saga('one-chicago','One Chicago','B5532F',[('Chicago','''tt2261391:* 2012 Chicago Fire
tt2805096:* 2014 Chicago P.D.
tt4655480:* 2015 Chicago Med''')])
saga('greys-anatomy',"Grey's Anatomy",'4A86A8',[('Seattle','''tt0413573:* 2005 Grey's Anatomy
tt0972412:* 2007 Private Practice
tt7053188:* 2018 Station 19''')])
saga('bridgerton','Bridgerton','6F8FC0',[('The ton','''tt8740790:* 2020 Bridgerton
tt14661396:* 2023 Queen Charlotte: A Bridgerton Story''')],[('The ton','tt14661396:* tt8740790:*')])

# Anime, a kind of its own (the owner, 2027-01-01). tools/dev/anime.txt: @id|name|colour|picture, #chapter, then
# "id[:season or *] year name", and ~#chapter|ids for the story's order. Checked against a public list of anime with
# their numbers (Fribb/anime-lists) when it's in /tmp/al/f.json
group('Anime')
def anime():
    cur=None; out=[]
    for l in open('tools/dev/anime.txt',encoding='utf-8').read().splitlines():
        if not l.strip(): continue
        if l[0]=='@': cur=[l[1:].split('|'),[],[]]; out.append(cur)
        elif l[0]=='#': cur[1].append([l[1:],[]])
        elif l[0]=='~': cur[2].append(tuple(l[2:].split('|')))
        else: cur[1][-1][1].append(l)
    for h,ch,st in out: saga(h[0],h[1],h[2],[(c,'\n'.join(x)) for c,x in ch],st or None,h[3] if len(h)>3 else None)
anime()

# The rest of the families, and what the ones above were missing (the owner, 2027-01-01: "faltan un monton").
# tools/dev/more_sagas.txt: @name|colour|group a new one, +id|chapter one above (no chapter: put in by its year), then
# "id[:season or *] year name". Each number matched by title and year against public lists (MovieTweetings, MovieLens,
# trailerdb) or looked up in public code.
def more():
    import re,unicodedata
    L=[]
    for l in open('tools/dev/more_sagas.txt',encoding='utf-8').read().splitlines():
        if not l.strip() or l[0]=='#': continue
        if l[0] in '@+': L.append((l,[]))
        else: L[-1][1].append(l)
    by={s['id']:s for s in S}
    for h,x in L:
        if h[0]=='@':
            name,color,g=h[1:].split('|'); group(g)
            id=re.sub(r'[^a-z0-9]+','-',''.join(c for c in unicodedata.normalize('NFKD',name.lower()) if not unicodedata.combining(c))).strip('-')
            if id in by: id+='-2'
            assert id not in by,id
            x=sorted(x,key=lambda l:int(l.split()[1]))
            k=[('S' if ':' in l.split()[0] else 'F') for l in x]
            saga(id,name,color,[('The films' if 'S' not in k else 'The series' if 'F' not in k else 'Films and series','\n'.join(x))],None,None)
            by[id]=S[-1]
        else:
            id,_,chapter=h[1:].partition('|'); s=by[id]
            x=[l for l in x if l.split()[0] not in s['titles'] and l.split()[0].split(':')[0] not in {t['id'] for t in s['titles'].values()}]
            if not x: continue
            new=films('\n'.join(x)); R=s['routes'][0]
            if chapter: R['chapters'].append({'name':chapter,'titles':new})
            for k in new:
                if not chapter:
                    done=False
                    for c in R['chapters']:
                        for n,o in enumerate(c['titles']):
                            if T[o]['year']>T[k]['year']: c['titles'].insert(n,k); done=True; break
                        if done: break
                    if not done: R['chapters'][-1]['titles'].append(k)
                s['titles'][k]=T[k]
                flat=[o for c in R['chapters'] for o in c['titles']]; n=flat.index(k)
                for r in s['routes'][1:]:
                    if chapter and n and flat[n-1] not in new or n==0:
                        (r['chapters'][-1] if n else r['chapters'][0])['titles'].insert(10**6 if n else 0,k)
                    else:
                        c=next(c for c in r['chapters'] if flat[n-1] in c['titles']); c['titles'].insert(c['titles'].index(flat[n-1])+1,k)

E={'marvel':'Superheroes','x-men':'Superheroes','star-wars':'Sci-fi and fantasy','breaking-bad':'Series','rocky':'Action','harry-potter':'Sci-fi and fantasy','middle-earth':'Sci-fi and fantasy','fast':'Action','john-wick':'Action','mission':'Action','jurassic':'Sci-fi and fantasy','matrix':'Sci-fi and fantasy','mad-max':'Action','terminator':'Sci-fi and fantasy','alien':'Sci-fi and fantasy','predator':'Sci-fi and fantasy','apes':'Sci-fi and fantasy','indiana-jones':'Action','pirates':'Sci-fi and fantasy','transformers':'Sci-fi and fantasy','hunger-games':'Sci-fi and fantasy','conjuring':'Horror','westeros':'Series','toy-story':'Family','shrek':'Family','despicable':'Family','bourne':'Action','yellowstone':'Series'}
for s in S:
    if s['id'] in E: s['group']=E[s['id']]
more()
assert all(s.get('group') for s in S),[s['id'] for s in S if not s.get('group')]
assert len({s['id'] for s in S})==len(S)
if os.path.exists('/tmp/ml/links.csv'):
    ml={'tt'+r['imdbId'].zfill(7):r['movieId'] for r in csv.DictReader(open('/tmp/ml/links.csv'))}
    nm={r['movieId']:r['title'] for r in csv.DictReader(open('/tmp/ml/movies.csv',encoding='utf-8'))}
    for s in S:
        for x in s['titles'].values():
            if x['type']=='movie' and x['id'] in ml and not any(f"({x['year']+d})" in nm[ml[x['id']]] for d in (-1,0,1)): print('not the same:',x,nm[ml[x['id']]])
if os.path.exists('/tmp/al/f.json'):
    kinds={}
    for x in json.load(open('/tmp/al/f.json')):
        for i in x.get('imdb_id') or []: kinds.setdefault(i,[]).append((x.get('type'),(x.get('season') or {}).get('tvdb')))
    for s in S:
        for x in s['titles'].values() if s['group']=='Anime' else []:
            k=kinds.get(x['id'])
            if not k: print('not in the list:',x)
            elif x['type']=='movie' and not any(t in('MOVIE','OVA','SPECIAL') for t,_ in k): print('not a film:',x,k)
            elif x['type']=='series' and not any(t in('TV','ONA') for t,_ in k): print('not a series:',x,k)
            elif x.get('season') and x['season'] not in [n for _,n in k]: print('no such season:',x,k)
print('sagas',len(S),'titles',sum(len(s['titles']) for s in S))
for f in ('launcher/src/main/assets/sagas.json','mobile/assets/sagas/sagas.json'):
    json.dump(S,open(f,'w'),ensure_ascii=False,separators=(',',':'))
