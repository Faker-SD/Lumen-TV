import 'package:flutter/material.dart';

import 'live_more.dart';
import 'livetv.dart';
import 'ui.dart';

const _lime = Color(0xFFD4FF3A);

/// A folder's name without the country in front: "US| SPORTS" → "SPORTS".
String folderLabel(String group) {
  final g = group.replaceFirst(RegExp(r'^\s*[A-Za-z]{2,4}\s*[|:\-–]\s*'), '').trim();
  return g.isEmpty ? (group.trim().isEmpty ? 'Other' : group.trim()) : g;
}

/// Every country and its folders, the hidden ones too: for Edit channels.
class _Country {
  final String code;
  final List<MapEntry<String, int>> folders = [];
  _Country(this.code);
  int get count => folders.fold(0, (a, f) => a + f.value);
}

List<_Country> _countries() {
  final by = <String, _Country>{};
  for (final e in Live.i.folders.entries) {
    (by[countryOf(e.key)] ??= _Country(countryOf(e.key))).folders.add(e);
  }
  final l = by.values.toList()..sort((a, b) => b.count - a.count);
  for (final c in l) {
    c.folders.sort((a, b) => folderLabel(a.key).toLowerCase().compareTo(folderLabel(b.key).toLowerCase()));
  }
  return l;
}

/// Live TV → Edit: countries and the folders inside them, on or off. Off on one device is off on all of them
/// (a country off is each of its folders off, so the TV takes it as it is).
class EditChannelsPage extends StatelessWidget {
  const EditChannelsPage({super.key});

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([ChannelPrefs.i, Live.i]),
        builder: (context, _) {
          final cs = _countries();
          final cp = ChannelPrefs.i;
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Edit channels')),
            body: cs.isEmpty
                ? Center(child: Text(Live.i.loading ? 'Loading channels…' : 'No channels yet.', style: const TextStyle(color: Ink2.soft)))
                : ListView(padding: const EdgeInsets.fromLTRB(12, 4, 12, 40), children: [
                    const Padding(
                      padding: EdgeInsets.fromLTRB(8, 4, 8, 14),
                      child: Text('Turn off a country or the folders inside it. What you turn off goes from Live TV on every device on your Lumen account.',
                          style: TextStyle(color: Ink2.soft)),
                    ),
                    for (final c in cs) _CountryRow(c, cp),
                    const SizedBox(height: 10),
                    ListTile(
                      leading: const Icon(Icons.visibility_off_rounded),
                      title: const Text('Hidden channels'),
                      subtitle: Text('${cp.hidden.length} channels hidden one by one', style: const TextStyle(color: Ink2.faint)),
                      trailing: const Icon(Icons.chevron_right_rounded),
                      onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const HiddenPage())),
                    ),
                  ]),
          );
        },
      );
}

class _CountryRow extends StatelessWidget {
  final _Country c;
  final ChannelPrefs cp;
  const _CountryRow(this.c, this.cp);

  @override
  Widget build(BuildContext context) {
    final off = c.folders.where((f) => cp.hiddenGroups.contains(f.key)).length;
    final on = off < c.folders.length;
    return Card(
      color: const Color(0xFF16181F),
      margin: const EdgeInsets.only(bottom: 8),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      child: ListTile(
        contentPadding: const EdgeInsets.fromLTRB(16, 4, 8, 4),
        title: Text(countryName(c.code), style: TextStyle(fontWeight: FontWeight.w800, color: on ? Colors.white : Colors.white38)),
        subtitle: Text(
            '${c.count} channels · ${c.folders.length} folder${c.folders.length == 1 ? '' : 's'}${off > 0 && on ? ' · $off off' : ''}',
            style: const TextStyle(color: Ink2.faint)),
        onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _FoldersPage(c.code))),
        trailing: Row(mainAxisSize: MainAxisSize.min, children: [
          Switch(value: on, activeColor: _lime, onChanged: (v) => cp.hideGroups(c.folders.map((f) => f.key), !v)),
          const Icon(Icons.chevron_right_rounded, color: Ink2.faint),
        ]),
      ),
    );
  }
}

class _FoldersPage extends StatelessWidget {
  final String code;
  const _FoldersPage(this.code);

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([ChannelPrefs.i, Live.i]),
        builder: (context, _) {
          final cp = ChannelPrefs.i;
          final c = _countries().where((x) => x.code == code).firstOrNull;
          final fs = c?.folders ?? const <MapEntry<String, int>>[];
          final allOn = fs.every((f) => !cp.hiddenGroups.contains(f.key));
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, title: Text(countryName(code)), actions: [
              TextButton(
                onPressed: () => cp.hideGroups(fs.map((f) => f.key), allOn),
                child: Text(allOn ? 'All off' : 'All on', style: const TextStyle(color: _lime)),
              ),
            ]),
            body: ListView.builder(
              padding: const EdgeInsets.only(bottom: 40),
              itemCount: fs.length,
              itemBuilder: (context, k) {
                final f = fs[k];
                final on = !cp.hiddenGroups.contains(f.key);
                return SwitchListTile(
                  activeColor: _lime,
                  value: on,
                  title: Text(folderLabel(f.key), style: TextStyle(fontWeight: FontWeight.w700, color: on ? Colors.white : Colors.white38)),
                  subtitle: Text('${f.value} channels', style: const TextStyle(color: Ink2.faint)),
                  onChanged: (v) => cp.hideGroup(f.key, !v),
                );
              },
            ),
          );
        },
      );
}
