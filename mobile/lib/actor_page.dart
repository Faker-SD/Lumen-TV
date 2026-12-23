import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'addons.dart';
import 'details.dart';
import 'home.dart';
import 'ui.dart';
import 'net_image.dart';
import 'zoom_route.dart';

/// The films and series an actor has been in, from Wikidata (free, no key; only the actor's name is asked),
/// newest first, each opening its page. Pictures from Metahub by the IMDb id, as the rows use.
Future<List<Preview>> actorTitles(String name) async {
  final n = name.replaceAll('"', '').replaceAll('\\', '').trim();
  if (n.isEmpty) return [];
  final q = 'SELECT ?imdb (SAMPLE(?l) AS ?name) (MIN(?d) AS ?date) (MAX(?s) AS ?series) WHERE { '
      'VALUES ?pl { "$n"@en "$n"@mul } ?p rdfs:label ?pl; wdt:P31 wd:Q5. ?film wdt:P161 ?p; wdt:P345 ?imdb; rdfs:label ?l. FILTER(lang(?l)="en" || lang(?l)="mul") '
      'FILTER NOT EXISTS{?film wdt:P31 wd:Q21191270} FILTER NOT EXISTS{?film wdt:P31 wd:Q3464665} '
      'OPTIONAL{?film wdt:P577 ?d} BIND(IF(EXISTS{?film wdt:P31/wdt:P279* wd:Q5398426},1,0) AS ?s) } '
      'GROUP BY ?imdb ORDER BY DESC(?date) LIMIT 120';
  final r = await http.get(Uri.https('query.wikidata.org', '/sparql', {'format': 'json', 'query': q}),
      headers: {'User-Agent': 'LumenMobile/1.0 (personal media app)', 'Accept': 'application/sparql-results+json'}).timeout(const Duration(seconds: 20));
  if (r.statusCode != 200) throw StateError('wikidata');
  final rows = ((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['results']['bindings'] as List).whereType<Map>();
  final out = <Preview>[];
  for (final b in rows) {
    final id = '${(b['imdb'] as Map?)?['value'] ?? ''}';
    if (!id.startsWith('tt')) continue;
    final date = '${(b['date'] as Map?)?['value'] ?? ''}';
    final series = '${(b['series'] as Map?)?['value'] ?? '0'}' == '1';
    out.add(Preview({
      'id': id,
      'type': series ? 'series' : 'movie',
      'name': '${(b['name'] as Map?)?['value'] ?? ''}',
      'poster': 'https://images.metahub.space/poster/medium/$id/img',
      'releaseInfo': date.length >= 4 ? date.substring(0, 4) : '',
    }));
  }
  return out;
}

class ActorPage extends StatefulWidget {
  final String name, photo;
  const ActorPage(this.name, this.photo, {super.key});
  @override
  State<ActorPage> createState() => _ActorPageState();
}

class _ActorPageState extends State<ActorPage> {
  late Future<List<Preview>> got = actorTitles(widget.name);

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Ink2.page,
      appBar: AppBar(backgroundColor: Ink2.bar, title: Text(widget.name)),
      body: FutureBuilder<List<Preview>>(
        future: got,
        builder: (context, s) {
          if (s.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
          if (s.hasError) {
            return Center(
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                const Text('Couldn\'t get their films. Check the connection.', style: TextStyle(color: Ink2.soft)),
                TextButton(onPressed: () => setState(() => got = actorTitles(widget.name)), child: const Text('Try again')),
              ]),
            );
          }
          final l = s.data ?? [];
          final films = l.where((t) => t.type == 'movie').toList(), shows = l.where((t) => t.type == 'series').toList();
          if (l.isEmpty) return const Center(child: Text('No films found for them.', style: TextStyle(color: Ink2.soft)));
          return ListView(padding: const EdgeInsets.only(bottom: 40), children: [
            if (widget.photo.isNotEmpty)
              Padding(
                padding: const EdgeInsets.all(16),
                child: Row(children: [
                  ClipOval(child: netImage(widget.photo, width: 96, height: 96, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const SizedBox(width: 96, height: 96))),
                  const SizedBox(width: 16),
                  Expanded(child: Text('${films.length} films · ${shows.length} series', style: const TextStyle(color: Ink2.soft))),
                ]),
              ),
            for (final part in [('Films', films), ('Series', shows)])
              if (part.$2.isNotEmpty) ...[
                Padding(padding: const EdgeInsets.fromLTRB(16, 12, 16, 10), child: Text(part.$1, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700))),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 10),
                  child: Wrap(runSpacing: 6, children: [
                    for (final t in part.$2)
                      PosterCard(t, sub: t.year, onTap: () => Navigator.of(context).push(ZoomRoute(builder: (_) => DetailsPage(t)))),
                  ]),
                ),
              ],
          ]);
        },
      ),
    );
  }
}

/// The cast of a film or series by its IMDb id, from Wikidata, when the add-on named only a few.
Future<List<String>> castOf(String imdb) async {
  if (!RegExp(r'^tt\d+$').hasMatch(imdb)) return [];
  final q = 'SELECT ?name (MIN(?o) AS ?ord) WHERE { ?film wdt:P345 "$imdb". ?film p:P161 ?st. ?st ps:P161 ?p. '
      'OPTIONAL{?st pq:P1545 ?o} ?p rdfs:label ?name. FILTER(lang(?name)="en" || lang(?name)="mul") } GROUP BY ?name ORDER BY ?ord LIMIT 40';
  try {
    final r = await http.get(Uri.https('query.wikidata.org', '/sparql', {'format': 'json', 'query': q}),
        headers: {'User-Agent': 'LumenMobile/1.0 (personal media app)', 'Accept': 'application/sparql-results+json'}).timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return [];
    final rows = ((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['results']['bindings'] as List).whereType<Map>();
    return [for (final b in rows) '${(b['name'] as Map?)?['value'] ?? ''}'].where((n) => n.isNotEmpty).toList();
  } catch (_) {
    return [];
  }
}

/// The other films of the same series ("Rocky" → Rocky II, III… and Creed), oldest first, from Wikidata:
/// the film's item asked by its IMDb id, then its film series' members (one query for both is slow).
Future<List<Preview>> sequelsOf(String imdb) async {
  if (!RegExp(r'^tt\d+$').hasMatch(imdb)) return [];
  const head = {'User-Agent': 'LumenMobile/1.0 (personal media app)', 'Accept': 'application/sparql-results+json'};
  Future<List<Map>> ask(String q) async {
    final r = await http.get(Uri.https('query.wikidata.org', '/sparql', {'format': 'json', 'query': q}), headers: head).timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return [];
    return ((jsonDecode(utf8.decode(r.bodyBytes)) as Map)['results']['bindings'] as List).whereType<Map>().toList();
  }

  try {
    final f = await ask('SELECT ?f WHERE { ?f wdt:P345 "$imdb" } LIMIT 1');
    final item = '${(f.isEmpty ? null : f.first['f'] as Map?)?['value'] ?? ''}'.split('/').last;
    if (!RegExp(r'^Q\d+$').hasMatch(item)) return [];
    final rows = await ask('SELECT ?imdb (SAMPLE(?l) AS ?name) (MIN(?d) AS ?date) WHERE { wd:$item wdt:P179 ?s. ?s wdt:P31/wdt:P279* wd:Q24856. '
        '?other wdt:P179 ?s; wdt:P345 ?imdb; rdfs:label ?l. FILTER(lang(?l)="en" || lang(?l)="mul") OPTIONAL{?other wdt:P577 ?d} } '
        'GROUP BY ?imdb ORDER BY ?date LIMIT 40');
    return [
      for (final b in rows)
        if ('${(b['imdb'] as Map?)?['value'] ?? ''}' case final id when id.startsWith('tt') && id != imdb)
          Preview({
            'id': id,
            'type': 'movie',
            'name': '${(b['name'] as Map?)?['value'] ?? ''}',
            'poster': 'https://images.metahub.space/poster/medium/$id/img',
            'releaseInfo': '${(b['date'] as Map?)?['value'] ?? ''}'.split('-').first,
          }),
    ];
  } catch (_) {
    return [];
  }
}
