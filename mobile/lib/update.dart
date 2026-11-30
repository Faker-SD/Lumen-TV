import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:url_launcher/url_launcher.dart';

/// This build's tag ("mobile-v0.2"), given when GitHub builds it; "dev" otherwise.
const String version = String.fromEnvironment('LUMEN_VERSION', defaultValue: 'dev');

class NewVersion {
  final String tag, page, ipa, notes;
  NewVersion(this.tag, this.page, this.ipa, this.notes);
}

/// [0, 2] from "mobile-v0.2"; empty when it isn't one.
List<int> _parts(String tag) {
  final m = RegExp(r'mobile-v(\d+(?:\.\d+)*)').firstMatch(tag);
  if (m == null) return [];
  return m.group(1)!.split('.').map(int.parse).toList();
}

bool _newer(String a, String b) {
  final x = _parts(a), y = _parts(b);
  if (x.isEmpty) return false;
  if (y.isEmpty) return true;
  for (var i = 0; i < x.length || i < y.length; i++) {
    final p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
    if (p != q) return p > q;
  }
  return false;
}

/// The newest Lumen Mobile on GitHub when it's newer than this one, else null.
Future<NewVersion?> checkForUpdate() async {
  try {
    final r = await http.get(Uri.parse('https://api.github.com/repos/Faker-SD/lumen-tv/releases?per_page=20'), headers: {'Accept': 'application/vnd.github+json'})
        .timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return null;
    NewVersion? best;
    for (final rel in jsonDecode(r.body) as List) {
      final tag = '${rel['tag_name']}';
      if (_parts(tag).isEmpty) continue;
      if (best != null && !_newer(tag, best.tag)) continue;
      String ipa = '';
      for (final a in (rel['assets'] ?? []) as List) {
        if ('${a['name']}'.endsWith('.ipa')) ipa = '${a['browser_download_url']}';
      }
      if (ipa.isEmpty) continue;
      best = NewVersion(tag, '${rel['html_url']}', ipa, '${rel['body'] ?? ''}');
    }
    if (best == null || !_newer(best.tag, version)) return null;
    return best;
  } catch (_) {
    return null;
  }
}

/// The list Feather reads for Lumen (its Sources): each new version shows there, to install over this one.
const String featherSource = 'https://github.com/Faker-SD/lumen-tv/releases/download/mobile-source/apps.json';

/// Lumen added to Feather's Sources, by Feather's own link; true when Feather opened.
Future<bool> openInFeather() => launchUrl(Uri.parse('feather://source/$featherSource'), mode: LaunchMode.externalApplication).catchError((_) => false);

/// "A new version is here": installed over this one from Feather, or its .ipa downloaded.
Future<void> offerUpdate(BuildContext context, NewVersion v) async {
  await showDialog(
    context: context,
    builder: (c) => AlertDialog(
      title: Text('Lumen Mobile ${v.tag.replaceFirst('mobile-', '')} is here'),
      content: Text('You have ${version.replaceFirst('mobile-', '')}. In Feather, Lumen\'s source has it: tap Update there and it goes over this one, your things kept.'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c), child: const Text('Later')),
        TextButton(
          onPressed: () {
            Navigator.pop(c);
            launchUrl(Uri.parse(v.ipa), mode: LaunchMode.externalApplication);
          },
          child: const Text('Download .ipa'),
        ),
        FilledButton(
          onPressed: () async {
            Navigator.pop(c);
            if (!await openInFeather()) launchUrl(Uri.parse(v.ipa), mode: LaunchMode.externalApplication);
          },
          child: const Text('Update in Feather'),
        ),
      ],
    ),
  );
}
