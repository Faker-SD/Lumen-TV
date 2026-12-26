import 'dart:convert';

import 'package:flutter/material.dart';
import 'sync.dart' show Account;
import 'ui.dart';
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
  // "mobile-test-v3.88": one still being tried, for those who get new versions first
  final m = RegExp(r'^mobile-(?:test-)?v(\d+(?:\.\d+)*)$').firstMatch(tag);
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

/// The last look for a new version got no answer: "newest" isn't said then.
bool updateUnknown = false;

DateTime? _looked;
String _told = '';

/// The newest one, when it hasn't been offered yet since Lumen opened: asked as Lumen opens and each time it's come
/// back to, at most every 15 minutes (the owner, 2026-12-26: Lumen left open behind other apps never said one was
/// there).
Future<NewVersion?> updateToTell() async {
  final now = DateTime.now();
  if (_looked != null && now.difference(_looked!) < const Duration(minutes: 15)) return null;
  _looked = now;
  final v = await checkForUpdate();
  if (updateUnknown) _looked = null;
  if (v == null || v.tag == _told) return null;
  _told = v.tag;
  return v;
}

/// The newest Lumen Mobile on GitHub when it's newer than this one, else null. A hundred releases are read: the TV's
/// are in the same list and come first, and past twenty of them the phone's were never seen.
Future<NewVersion?> checkForUpdate() async {
  updateUnknown = true;
  try {
    final early = await Account.i.early();
    final r = await http.get(Uri.parse('https://api.github.com/repos/Faker-SD/lumen-tv/releases?per_page=100'), headers: {'Accept': 'application/vnd.github+json'})
        .timeout(const Duration(seconds: 15));
    if (r.statusCode != 200) return null;
    updateUnknown = false;
    NewVersion? best;
    for (final rel in jsonDecode(r.body) as List) {
      final tag = '${rel['tag_name']}';
      if (_parts(tag).isEmpty || !early && tag.startsWith('mobile-test-')) continue;
      if (best != null && !_newer(tag, best.tag)) continue;
      String ipa = '';
      for (final a in (rel['assets'] ?? []) as List) {
        if ('${a['name']}'.endsWith('.ipa')) ipa = '${a['browser_download_url']}';
      }
      if (ipa.isEmpty) continue;
      best = NewVersion(tag, '${rel['html_url']}', ipa, '${rel['body'] ?? ''}');
    }
    // as it's told: its number alone
    if (best == null || !_newer(best.tag, version)) return null;
    return NewVersion(best.tag.replaceFirst('mobile-test-', 'mobile-'), best.page, best.ipa, best.notes);
  } catch (_) {
    return null;
  }
}

/// The list Feather reads for Lumen (its Sources): each new version shows there, to install over this one.
const String featherSource = 'https://github.com/Faker-SD/lumen-tv/releases/download/mobile-source/apps.json';

/// Lumen added to Feather's Sources, by Feather's own link; true when Feather opened.
Future<bool> openInFeather() => launchUrl(Uri.parse('feather://source/$featherSource'), mode: LaunchMode.externalApplication).catchError((_) => false);

/// The new .ipa handed straight to Feather (its own "feather://install/<url>" link): it asks "Download and install?"
/// and keeps it ready to sign and install; adding the source again only said it was already there (the owner,
/// 2026-12-15). True when Feather opened.
Future<bool> installInFeather(String ipa) =>
    launchUrl(Uri.parse('feather://install/$ipa'), mode: LaunchMode.externalApplication).catchError((_) => false);

/// "A new version is here": installed over this one from Feather, or its .ipa downloaded. A newer look (the
/// owner, 2026-12-13: it looked plain): a sheet from the bottom, the new number large, what's new, one big key.
Future<void> offerUpdate(BuildContext context, NewVersion v) async {
  final orange = Ink2.accent;
  final now = v.tag.replaceFirst('mobile-', '');
  final had = version.replaceFirst('mobile-', '');
  // what's new: the release's first lines, plain
  final news = v.notes
      .split('\n')
      .map((l) => l.replaceAll(RegExp(r'^[\s#*\-•]+'), '').trim())
      .where((l) => l.isNotEmpty && !l.startsWith('http'))
      .take(4)
      .toList();
  await showModalBottomSheet(
    context: context,
    backgroundColor: const Color(0xFF141417),
    isScrollControlled: true,
    showDragHandle: true,
    shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(28))),
    builder: (c) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(22, 0, 22, 14),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Center(
            child: Container(
              width: 72,
              height: 72,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: LinearGradient(colors: [Color(0xFFFF8A5B), orange], begin: Alignment.topLeft, end: Alignment.bottomRight),
                boxShadow: [BoxShadow(color: orange.withValues(alpha: 0.45), blurRadius: 24)],
              ),
              child: const Icon(Icons.rocket_launch_rounded, color: Colors.white, size: 36),
            ),
          ),
          const SizedBox(height: 16),
          const Text('A new Lumen is here', textAlign: TextAlign.center, style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
          const SizedBox(height: 10),
          Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            _Pill(had, faded: true),
            const Padding(padding: EdgeInsets.symmetric(horizontal: 10), child: Icon(Icons.arrow_forward_rounded, color: Colors.white54, size: 18)),
            _Pill(now),
          ]),
          if (news.isNotEmpty) ...[
            const SizedBox(height: 18),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(color: const Color(0xFF1E1E23), borderRadius: BorderRadius.circular(16)),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('WHAT\'S NEW', style: TextStyle(color: Colors.white54, fontSize: 12, fontWeight: FontWeight.w600, letterSpacing: 0.8)),
                const SizedBox(height: 8),
                for (final n in news)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 6),
                    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Padding(padding: EdgeInsets.only(top: 6, right: 8), child: Icon(Icons.circle, size: 6, color: orange)),
                      Expanded(child: Text(n, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 14, height: 1.3))),
                    ]),
                  ),
              ]),
            ),
          ],
          const SizedBox(height: 12),
          const Text('Your things stay: it goes over this one.', textAlign: TextAlign.center, style: TextStyle(color: Colors.white54, fontSize: 13)),
          const SizedBox(height: 16),
          FilledButton.icon(
            style: FilledButton.styleFrom(
                backgroundColor: orange,
                foregroundColor: Colors.white,
                padding: const EdgeInsets.symmetric(vertical: 15),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
            onPressed: () async {
              Navigator.pop(c);
              if (!await installInFeather(v.ipa)) launchUrl(Uri.parse(v.ipa), mode: LaunchMode.externalApplication);
            },
            icon: const Icon(Icons.system_update_rounded),
            label: const Text('Update in Feather', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(height: 6),
          Row(children: [
            Expanded(
                child: TextButton(
                    onPressed: () {
                      Navigator.pop(c);
                      launchUrl(Uri.parse(v.ipa), mode: LaunchMode.externalApplication);
                    },
                    child: const Text('Download .ipa', style: TextStyle(color: Colors.white70)))),
            Expanded(child: TextButton(onPressed: () => Navigator.pop(c), child: const Text('Later', style: TextStyle(color: Colors.white70)))),
          ]),
        ]),
      ),
    ),
  );
}

class _Pill extends StatelessWidget {
  final String text;
  final bool faded;
  const _Pill(this.text, {this.faded = false});
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
        decoration: BoxDecoration(
          color: faded ? Colors.white10 : const Color(0x33FF6A3D),
          borderRadius: BorderRadius.circular(20),
          border: Border.all(color: faded ? Colors.white12 : Ink2.accent),
        ),
        child: Text(text, style: TextStyle(fontWeight: FontWeight.w700, color: faded ? Colors.white54 : Colors.white)),
      );
}
