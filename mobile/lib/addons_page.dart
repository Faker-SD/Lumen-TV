import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import 'addons.dart';
import 'prefs.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';
import 'net_image.dart';

const _card = Color(0xFF1A1A1C);
const _chip = Color(0xFF23262E);

/// Add-ons, laid out as the owner showed (2026-11-30): how many there are, one to add, and each in a card —
/// its picture, name and version, on or off, up, down, read again, its settings, take off; what it gives and says.
class AddonsPage extends StatefulWidget {
  const AddonsPage({super.key});
  @override
  State<AddonsPage> createState() => _AddonsPageState();
}

class _AddonsPageState extends State<AddonsPage> {
  final field = TextEditingController();
  bool busy = false;

  Future<void> _add() async {
    if (field.text.trim().isEmpty) return;
    setState(() => busy = true);
    final err = await Store.i.addAddon(field.text);
    if (!mounted) return;
    setState(() => busy = false);
    if (err == null) field.clear();
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'Added')));
  }

  Widget _head(String s) => Padding(padding: const EdgeInsets.fromLTRB(6, 22, 6, 10), child: Text(s, style: const TextStyle(color: Ink2.soft, fontWeight: FontWeight.w800, letterSpacing: 0.4)));

  Widget _stat(String n, String label) => Expanded(
        child: Column(children: [
          Text(n, style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w900)),
          Text(label, style: const TextStyle(color: Ink2.soft)),
        ]),
      );

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Store.i,
        builder: (context, _) {
          final all = Store.i.every;
          final on = all.where((a) => !Store.i.off.contains(a.url)).length;
          final cats = all.fold<int>(0, (n, a) => n + a.catalogs.length);
          return Scaffold(
            backgroundColor: Ink2.bg,
            appBar: AppBar(backgroundColor: Ink2.bg, centerTitle: true, title: const Text('Add-ons', style: TextStyle(fontWeight: FontWeight.w800))),
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 120), children: [
              _head('Overview'),
              Container(
                padding: const EdgeInsets.symmetric(vertical: 20),
                decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(24)),
                child: Row(children: [
                  _stat('${all.length}', 'Add-ons'),
                  Container(width: 1, height: 44, color: Colors.white12),
                  _stat('$on', 'Active'),
                  Container(width: 1, height: 44, color: Colors.white12),
                  _stat('$cats', 'Catalogs'),
                ]),
              ),
              _head('Add an add-on'),
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(24)),
                child: Column(children: [
                  TextField(
                    controller: field,
                    onSubmitted: (_) => _add(),
                    decoration: InputDecoration(
                      hintText: 'Add-on link (…/manifest.json)',
                      filled: true,
                      fillColor: const Color(0xFF14161B),
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: const BorderSide(color: Colors.white12)),
                      enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: const BorderSide(color: Colors.white12)),
                    ),
                  ),
                  const SizedBox(height: 12),
                  SizedBox(
                    width: double.infinity,
                    height: 52,
                    child: FilledButton(
                      style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
                      onPressed: busy ? null : _add,
                      child: busy ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2)) : const Text('Install add-on', style: TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
                    ),
                  ),
                  const SizedBox(height: 10),
                  const Text('Trakt, Jellyfin, Emby and the like: make your own link on that add-on\'s page (signed in there), copy it, paste it here. A stremio:// link or the page\'s address works too.',
                      style: TextStyle(color: Colors.white54, fontSize: 13)),
                ]),
              ),
              _head('Installed add-ons'),
              for (var k = 0; k < all.length; k++) _AddonCard(all[k], k, all.length),
            ]),
          );
        },
      );
}

class _AddonCard extends StatelessWidget {
  final Addon a;
  final int at, count;
  const _AddonCard(this.a, this.at, this.count);

  Widget _tag(String s) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(color: _chip, borderRadius: BorderRadius.circular(14)),
        child: Text(s, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 12, color: Colors.white70)),
      );

  /// Read again, its settings, its rows, Continue watching, take it off: one sheet.
  Future<void> _more(BuildContext context) async {
    final out = AppPrefs.i.noResume.contains(a.url);
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(title: Text(a.name, style: const TextStyle(fontWeight: FontWeight.w800))),
          ListTile(leading: const Icon(Icons.refresh_rounded, color: Color(0xFF4DA3FF)), title: const Text('Read again'), onTap: () => Navigator.pop(c, 'again')),
          if (a.configurable)
            ListTile(leading: const Icon(Icons.settings_rounded, color: Color(0xFFE88BB0)), title: const Text('Its settings'), onTap: () => Navigator.pop(c, 'settings')),
          if (a.catalogs.isNotEmpty)
            ListTile(leading: const Icon(Icons.fact_check_rounded), title: Text('Check its ${a.catalogs.length} row${a.catalogs.length == 1 ? '' : 's'}'), onTap: () => Navigator.pop(c, 'check')),
          ListTile(
            leading: Icon(out ? Icons.history_rounded : Icons.history_toggle_off_rounded),
            title: Text(out ? 'Put back in Continue watching' : 'Keep out of Continue watching'),
            subtitle: Text(out ? 'What it plays is kept out of Continue watching now.' : 'For live sports and channels: nothing it plays goes in Continue watching.',
                style: const TextStyle(color: Ink2.faint)),
            onTap: () => Navigator.pop(c, 'resume'),
          ),
          ListTile(leading: const Icon(Icons.delete_rounded, color: Color(0xFFE5707E)), title: const Text('Take it off'), onTap: () => Navigator.pop(c, 'off')),
        ]),
      ),
    );
    if (pick == null || !context.mounted) return;
    switch (pick) {
      case 'again':
        final ok = await Store.i.refreshAddon(a);
        if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(ok ? '${a.name} is up to date.' : '${a.name} didn\'t answer.')));
      case 'settings':
        launchUrl(Uri.parse(a.configure), mode: LaunchMode.inAppBrowserView);
      case 'check':
        Navigator.of(context).push(MaterialPageRoute(builder: (_) => _RowsCheck(a)));
      case 'resume':
        await AppPrefs.i.setNoResume(a.url, !out);
        Account.i.sync();
        if (context.mounted) {
          ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(out ? '${a.name} goes in Continue watching again.' : 'Nothing from ${a.name} goes in Continue watching now.')));
        }
      case 'off':
        final yes = await showDialog<bool>(
          context: context,
          builder: (c) => AlertDialog(
            title: Text('Take off ${a.name}?'),
            actions: [
              TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Keep')),
              TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Take off')),
            ],
          ),
        );
        if (yes == true) Store.i.removeAddon(a);
    }
  }

  @override
  Widget build(BuildContext context) {
    final on = !Store.i.off.contains(a.url);
    final types = a.types.map((t) => t.isEmpty ? t : '${t[0].toUpperCase()}${t.substring(1)}').join(' / ');
    return Container(
      margin: const EdgeInsets.only(bottom: 14),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(24)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(16),
            child: Container(
              width: 64,
              height: 64,
              color: const Color(0xFF1F2A30),
              child: a.logo.startsWith('http')
                  ? netImage(a.logo, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.extension_rounded, color: Color(0xFF6FB6E8), size: 30))
                  : const Icon(Icons.extension_rounded, color: Color(0xFF6FB6E8), size: 30),
            ),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(a.quietNow ? 'Not answering' : a.name, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
              if (a.quietNow)
                Text('${Uri.tryParse(a.url)?.host ?? 'This add-on'} didn\'t answer. Tap ↻ to ask again.', style: const TextStyle(color: Colors.orangeAccent, fontSize: 13)),
              if (a.version.isNotEmpty) Text('Version ${a.version}', style: const TextStyle(color: Ink2.soft)),
            ]),
          ),
          Switch(value: on, activeColor: Ink2.accent, onChanged: (v) => Store.i.setAddonOn(a, v)),
        ]),
        const SizedBox(height: 6),
        Row(mainAxisAlignment: MainAxisAlignment.end, children: [
          if (at > 0) IconButton(tooltip: 'Up', icon: const Icon(Icons.arrow_upward_rounded), onPressed: () => Store.i.moveAddon(a, -1)),
          if (at < count - 1) IconButton(tooltip: 'Down', icon: const Icon(Icons.arrow_downward_rounded), onPressed: () => Store.i.moveAddon(a, 1)),
          // the rest in one place (the owner, 2026-12-04: too many buttons)
          IconButton(tooltip: 'More', icon: const Icon(Icons.more_horiz_rounded), onPressed: () => _more(context)),
        ]),
        const Divider(color: Colors.white12),
        const SizedBox(height: 6),
        Wrap(spacing: 8, runSpacing: 8, children: [
          _tag(on ? 'Active' : 'Off'),
          _tag('${a.resources.length} resource${a.resources.length == 1 ? '' : 's'}'),
          if (a.catalogs.isNotEmpty) _tag('${a.catalogs.length} catalog${a.catalogs.length == 1 ? '' : 's'}'),
          if (a.configurable) _tag('Configurable'),
          ListenableBuilder(
            listenable: AppPrefs.i,
            builder: (_, __) => AppPrefs.i.noResume.contains(a.url) ? _tag('Not in Continue watching') : const SizedBox.shrink(),
          ),
        ]),
        if (a.description.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 12), child: Text(a.description, style: const TextStyle(color: Colors.white70, height: 1.35))),
        Padding(
          padding: const EdgeInsets.only(top: 10),
          child: Text([if (types.isNotEmpty) types, a.resources.join(', ')].where((x) => x.isNotEmpty).join(' • '), style: const TextStyle(color: Ink2.faint)),
        ),
      ]),
    );
  }
}

/// An add-on's catalogs asked one by one: how many titles each gave, or why not, in plain words.
class _RowsCheck extends StatefulWidget {
  final Addon a;
  const _RowsCheck(this.a);
  @override
  State<_RowsCheck> createState() => _RowsCheckState();
}

class _RowsCheckState extends State<_RowsCheck> {
  final said = <int, String>{};

  @override
  void initState() {
    super.initState();
    _run();
  }

  Future<void> _run() async {
    for (var k = 0; k < widget.a.catalogs.length; k++) {
      if (!mounted) return;
      final c = widget.a.catalogs[k];
      String r;
      try {
        r = await checkCatalog(widget.a, c);
      } on AddonTrouble catch (e) {
        r = e.why;
      } catch (_) {
        r = 'Didn\'t answer';
      }
      if (mounted) setState(() => said[k] = r);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cats = widget.a.catalogs;
    final off = Store.i.off.contains(widget.a.url);
    return Scaffold(
      backgroundColor: Ink2.bg,
      appBar: AppBar(backgroundColor: Ink2.bg, title: Text('${widget.a.name} · rows')),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        if (off) const Padding(padding: EdgeInsets.only(bottom: 12), child: Text('This add-on is off, so Movies doesn\'t show its rows.', style: TextStyle(color: Colors.orangeAccent))),
        for (var k = 0; k < cats.length; k++)
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text('${cats[k].name} · ${cats[k].type}', style: const TextStyle(fontWeight: FontWeight.w700)),
            subtitle: Text(said[k] ?? 'Asking…', style: TextStyle(color: (said[k] ?? '').contains(' titles') ? const Color(0xFF7BD88F) : Ink2.soft)),
            trailing: said[k] == null ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)) : null,
          ),
      ]),
    );
  }
}
