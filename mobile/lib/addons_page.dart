import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:url_launcher/url_launcher.dart';

import 'addons.dart';
import 'prefs.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';
import 'menu_look.dart';
import 'net_image.dart';

const _card = Color(0xFF1A1A1C);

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
            // a newer look, simpler (the owner, 2026-12-13): the count in one line, the link and Install in one row
            // (or paste and install in one tap), then the add-ons in one list to drag into order; a tap opens one
            body: ListView(padding: const EdgeInsets.fromLTRB(16, 0, 16, 120), children: [
              Container(
                margin: const EdgeInsets.only(top: 6),
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(20),
                  gradient: const LinearGradient(colors: [Color(0xFF2A1A14), Color(0xFF1A1A1C)]),
                  border: Border.all(color: Colors.white10),
                ),
                child: Row(children: [
                  const MenuIcon(Icons.extension_rounded, Color(0xFFFF6A3D), size: 44),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('${all.length} add-ons · $on on', style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                      Text('$cats catalogs for your rows, and the sources when you press Play', style: const TextStyle(color: Ink2.soft, fontSize: 13)),
                    ]),
                  ),
                ]),
              ),
              menuHead('Add one'),
              Row(children: [
                Expanded(
                  child: TextField(
                    controller: field,
                    onSubmitted: (_) => _add(),
                    autocorrect: false,
                    decoration: InputDecoration(
                      hintText: 'Paste its link (…/manifest.json)',
                      prefixIcon: const Icon(Icons.link_rounded),
                      filled: true,
                      fillColor: _card,
                      contentPadding: const EdgeInsets.symmetric(vertical: 14),
                      border: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: BorderSide.none),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                SizedBox(
                  height: 50,
                  child: FilledButton(
                    style: FilledButton.styleFrom(
                        backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
                    onPressed: busy
                        ? null
                        : () async {
                            // empty: what's copied is pasted and installed at once
                            if (field.text.trim().isEmpty) {
                              final d = await Clipboard.getData(Clipboard.kTextPlain);
                              if ((d?.text ?? '').trim().isEmpty) return;
                              field.text = d!.text!.trim();
                            }
                            _add();
                          },
                    child: busy
                        ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                        : ListenableBuilder(
                            listenable: field,
                            builder: (_, __) => Text(field.text.trim().isEmpty ? 'Paste' : 'Install', style: const TextStyle(fontWeight: FontWeight.w800)),
                          ),
                  ),
                ),
              ]),
              const Padding(
                padding: EdgeInsets.fromLTRB(6, 8, 6, 0),
                child: Text('Trakt, Jellyfin, Emby and the like: make your link on that add-on\'s page, copy it, then Paste here. A stremio:// link works too.',
                    style: TextStyle(color: Colors.white54, fontSize: 12.5)),
              ),
              menuHead('Your add-ons · drag ⠿ to order'),
              Container(
                decoration: BoxDecoration(color: _card, borderRadius: BorderRadius.circular(16)),
                clipBehavior: Clip.antiAlias,
                child: Material(
                  color: Colors.transparent,
                  child: ReorderableListView(
                    shrinkWrap: true,
                    physics: const NeverScrollableScrollPhysics(),
                    buildDefaultDragHandles: false,
                    onReorder: (a, b) {
                      if (b > a) b--;
                      if (a != b) Store.i.moveAddon(all[a], b - a);
                    },
                    children: [
                      for (var k = 0; k < all.length; k++)
                        Column(key: ValueKey(all[k].url), children: [
                          if (k > 0) const Divider(height: 1, thickness: 0.5, indent: 104, color: Colors.white12),
                          _AddonCard(all[k], k, all.length),
                        ]),
                    ],
                  ),
                ),
              ),
            ]),
          );
        },
      );
}

class _AddonCard extends StatelessWidget {
  final Addon a;
  final int at, count;
  const _AddonCard(this.a, this.at, this.count);


  /// Read again, its settings, its rows, Continue watching, take it off: one sheet.
  Future<void> _more(BuildContext context) async {
    final out = AppPrefs.i.noResume.contains(a.url);
    final pick = await showModalBottomSheet<String>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(
            title: Text(a.name, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
            subtitle: a.description.isEmpty
                ? null
                : Text(a.description, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft)),
          ),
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
    return MenuRow(
      dim: !on,
      onTap: () => _more(context),
      lead: [
        ReorderableDragStartListener(index: at, child: const Icon(Icons.drag_indicator_rounded, color: Colors.white38)),
        ClipRRect(
          borderRadius: BorderRadius.circular(11),
          child: Container(
            width: 44,
            height: 44,
            color: const Color(0xFF1F2A30),
            child: a.logo.startsWith('http')
                ? netImage(a.logo, fit: BoxFit.cover, errorBuilder: (_, __, ___) => const Icon(Icons.extension_rounded, color: Color(0xFF6FB6E8)))
                : const Icon(Icons.extension_rounded, color: Color(0xFF6FB6E8)),
          ),
        ),
      ],
      title: a.quietNow ? (Uri.tryParse(a.url)?.host ?? 'Not answering') : a.name,
      sub: a.quietNow
          ? 'Not answering · tap, then Read again'
          : [
              if (a.version.isNotEmpty) 'v${a.version}',
              if (a.catalogs.isNotEmpty) '${a.catalogs.length} catalog${a.catalogs.length == 1 ? '' : 's'}',
              if (types.isNotEmpty) types,
              if (AppPrefs.i.noResume.contains(a.url)) 'not in Continue watching',
            ].join(' · '),
      trail: [Switch(value: on, activeTrackColor: Ink2.accent, onChanged: (v) => Store.i.setAddonOn(a, v))],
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
