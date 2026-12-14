import 'package:flutter/material.dart';

import 'live_more.dart';
import 'livetv.dart';
import 'net_image.dart';
import 'ui.dart';

const _lime = Color(0xFFFF6A3D);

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
  final counted = by.values.toList()..sort((a, b) => b.count - a.count);
  final order = ChannelPrefs.i.sortCountries(counted.map((c) => c.code));
  final l = [for (final k in order) by[k]!];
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
                : ReorderableListView.builder(
                    buildDefaultDragHandles: false,
                    padding: const EdgeInsets.fromLTRB(12, 4, 12, 40),
                    header: const Padding(
                      padding: EdgeInsets.fromLTRB(10, 4, 10, 14),
                      child: Text(
                          'Turn off a country or the folders inside it, and drag the countries into your order (hold one to send it to the top or the bottom). '
                          'What you change here changes on every device on your Lumen account. Search still finds what\'s off.',
                          style: TextStyle(color: Colors.white54, fontSize: 13)),
                    ),
                    footer: ListTile(
                      leading: const Icon(Icons.visibility_off_rounded),
                      title: const Text('Hidden channels'),
                      subtitle: Text('${cp.hidden.length} channels hidden one by one', style: const TextStyle(color: Ink2.faint)),
                      trailing: const Icon(Icons.chevron_right_rounded),
                      onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const HiddenPage())),
                    ),
                    itemCount: cs.length,
                    onReorder: (from, to) {
                      final codes = cs.map((c) => c.code).toList();
                      if (to > from) to--;
                      codes.insert(to, codes.removeAt(from));
                      cp.setCountryOrder(codes);
                    },
                    itemBuilder: (context, k) => _CountryRow(cs[k], cp, k, cs.map((c) => c.code).toList(), key: ValueKey(cs[k].code)),
                  ),
          );
        },
      );
}

class _CountryRow extends StatelessWidget {
  final _Country c;
  final ChannelPrefs cp;
  final int at;
  final List<String> codes;
  const _CountryRow(this.c, this.cp, this.at, this.codes, {super.key});

  Future<void> _menu(BuildContext context) async {
    final to = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (s) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Padding(padding: const EdgeInsets.all(16), child: Text(countryName(c.code), style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800))),
          ListTile(leading: const Icon(Icons.vertical_align_top_rounded), title: const Text('Move to the top'), onTap: () => Navigator.pop(s, 'top')),
          ListTile(leading: const Icon(Icons.arrow_upward_rounded), title: const Text('Move up'), onTap: () => Navigator.pop(s, 'up')),
          ListTile(leading: const Icon(Icons.arrow_downward_rounded), title: const Text('Move down'), onTap: () => Navigator.pop(s, 'down')),
          ListTile(leading: const Icon(Icons.vertical_align_bottom_rounded), title: const Text('Move to the bottom'), onTap: () => Navigator.pop(s, 'bottom')),
          ListTile(leading: const Icon(Icons.edit_outlined), title: const Text('Rename'), onTap: () => Navigator.pop(s, 'rename')),
        ]),
      ),
    );
    if (to == null) return;
    if (to == 'rename') {
      if (!context.mounted) return;
      final box = TextEditingController(text: countryName(c.code));
      final v = await showDialog<String>(
        context: context,
        builder: (d) => AlertDialog(
          title: Text('Name for ${c.code}'),
          content: TextField(controller: box, autofocus: true),
          actions: [
            TextButton(onPressed: () => Navigator.pop(d, ''), child: const Text('Its own name')),
            TextButton(onPressed: () => Navigator.pop(d, box.text), child: const Text('Save')),
          ],
        ),
      );
      if (v != null) await cp.renameCountry(c.code, v);
      return;
    }
    final l = List.of(codes)..remove(c.code);
    final i = switch (to) { 'top' => 0, 'up' => (at - 1).clamp(0, l.length), 'down' => (at + 1).clamp(0, l.length), _ => l.length };
    l.insert(i, c.code);
    await cp.setCountryOrder(l);
  }

  @override
  Widget build(BuildContext context) {
    final off = c.folders.where((f) => cp.hiddenGroups.contains(f.key)).length;
    final on = off < c.folders.length;
    final flag = flagUrl(c.code);
    String n(int v) => v >= 1000 ? '${v ~/ 1000},${'${v % 1000}'.padLeft(3, '0')}' : '$v';
    // a newer row: the drag handle, the round flag, the name and its counts, a switch (the owner, 2026-12-14)
    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(color: const Color(0xFF1C1C1E), borderRadius: BorderRadius.circular(16), border: Border.all(color: Colors.white.withValues(alpha: 0.06))),
      child: Material(
        type: MaterialType.transparency,
        child: InkWell(
          borderRadius: BorderRadius.circular(16),
          onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => _FoldersPage(c.code))),
          onLongPress: () => _menu(context),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(4, 10, 8, 10),
            child: Row(children: [
              ReorderableDragStartListener(index: at, child: const Padding(padding: EdgeInsets.all(8), child: Icon(Icons.drag_indicator_rounded, color: Colors.white30, size: 20))),
              Opacity(
                opacity: on ? 1 : 0.4,
                child: Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(shape: BoxShape.circle, color: const Color(0xFF2C2C30), border: Border.all(color: Colors.white.withValues(alpha: 0.15))),
                  clipBehavior: Clip.antiAlias,
                  child: flag.isEmpty
                      ? const Icon(Icons.public_rounded, color: Colors.white60, size: 20)
                      : netImage(flag, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.public_rounded, color: Colors.white60, size: 20)),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(countryName(c.code), maxLines: 1, overflow: TextOverflow.ellipsis, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: on ? Colors.white : Colors.white38)),
                  const SizedBox(height: 2),
                  Row(children: [
                    Flexible(
                      child: Text('${n(c.count)} channels · ${c.folders.length} folder${c.folders.length == 1 ? '' : 's'}',
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12.5, color: Colors.white54)),
                    ),
                    if (off > 0 && on) ...[
                      const SizedBox(width: 6),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
                        decoration: BoxDecoration(color: _lime.withValues(alpha: 0.18), borderRadius: BorderRadius.circular(6)),
                        child: Text('$off off', style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: _lime)),
                      ),
                    ],
                  ]),
                ]),
              ),
              Transform.scale(
                scale: 0.85,
                child: Switch.adaptive(value: on, activeTrackColor: _lime, onChanged: (v) => cp.hideGroups(c.folders.map((f) => f.key), !v)),
              ),
              const Icon(Icons.chevron_right_rounded, color: Colors.white30, size: 20),
            ]),
          ),
        ),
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
