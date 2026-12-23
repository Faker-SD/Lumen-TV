import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'ui.dart';

/// The built-in pictures, the same as on the PC and the TV (DiceBear: assets/avatars/LICENSE.txt).
final profileAvatars = [
  for (var i = 1; i <= 12; i++) 'lorelei_$i',
  for (var i = 1; i <= 12; i++) 'notionists_$i',
  for (var i = 1; i <= 8; i++) 'openpeeps_$i',
  for (var i = 1; i <= 8; i++) 'pixelart_$i',
  for (var i = 1; i <= 4; i++) 'bottts_$i',
  for (var i = 1; i <= 4; i++) 'thumbs_$i',
];

/// The profiles, the same on the phone, the PC and the TV through the Lumen account (owner, 2026-12-03):
/// each one's name and picture, in order. Which one is in use is this phone's own.
class Profiles extends ChangeNotifier {
  Profiles._();
  static final Profiles i = Profiles._();
  static const max = 5;

  List<Map<String, String>> all = [
    {'name': 'Me', 'avatar': ''},
  ];
  int at = 0;

  Map<String, String> get me => all[at.clamp(0, all.length - 1)];

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    try {
      final j = jsonDecode(p.getString('profiles') ?? '[]') as List;
      final l = [
        for (final o in j)
          if (o is Map && '${o['name'] ?? ''}'.trim().isNotEmpty) {'name': '${o['name']}'.trim(), 'avatar': '${o['avatar'] ?? ''}'},
      ];
      // none kept (signed out, a clean start): the one profile Lumen starts with, not the last account's in memory
      // (the owner, 2026-12-22: signed out, Faker was still there)
      all = l.isNotEmpty ? l : [{'name': 'Me', 'avatar': ''}];
    } catch (_) {
      all = [{'name': 'Me', 'avatar': ''}];
    }
    at = (p.getInt('profile_at') ?? 0).clamp(0, all.length - 1);
    notifyListeners();
  }

  Future<void> _save() async {
    final p = await SharedPreferences.getInstance();
    await p.setString('profiles', jsonEncode(all));
    await p.setInt('profile_at', at);
    notifyListeners();
  }

  String forSync() => jsonEncode(all);

  /// The account's, place by place; none removed here.
  Future<void> take(List theirs) async {
    for (var k = 0; k < theirs.length && k < max; k++) {
      final o = theirs[k];
      if (o is! Map) continue;
      final name = '${o['name'] ?? ''}'.trim();
      if (name.isEmpty) continue;
      final m = {'name': name, 'avatar': '${o['avatar'] ?? ''}'};
      k < all.length ? all[k] = m : all.add(m);
    }
    await _save();
  }

  Future<void> use(int k) async {
    at = k;
    await _save();
  }

  Future<void> edit(int k, {String? name, String? avatar}) async {
    all[k] = {'name': (name ?? all[k]['name']!).trim(), 'avatar': avatar ?? all[k]['avatar']!};
    await _save();
  }

  /// Taken off (never the last one): the one in use moves to the first if it was this.
  Future<void> remove(int k) async {
    if (all.length < 2 || k < 0 || k >= all.length) return;
    all.removeAt(k);
    if (at >= all.length || at == k) at = 0;
    if (at > k) at--;
    await _save();
  }

  Future<void> add(String name) async {
    if (all.length >= max || name.trim().isEmpty) return;
    all.add({'name': name.trim(), 'avatar': ''});
    await _save();
  }
}

/// A profile's round picture, or its first letter on Lumen's orange.
class ProfileFace extends StatelessWidget {
  final Map<String, String> p;
  final double size;
  const ProfileFace(this.p, {super.key, this.size = 44});
  @override
  Widget build(BuildContext context) {
    final a = p['avatar'] ?? '';
    final name = p['name'] ?? '';
    return ClipOval(
      child: SizedBox(
        width: size,
        height: size,
        child: profileAvatars.contains(a)
            ? Image.asset('assets/avatars/$a.png', fit: BoxFit.cover)
            // no picture chosen: a person (the owner, 2026-12-21), not a letter
            : ColoredBox(
                color: Ink2.accent,
                child: Center(child: Icon(Icons.person_rounded, size: size * 0.66, color: Colors.white, semanticLabel: name)),
              ),
      ),
    );
  }
}

/// Who's watching: change to another, edit this one's name and picture, or add one.
/// [settings]: a Settings line under the profiles, for a Home with no Settings key of its own (the Hub).
Future<void> showProfiles(BuildContext context, {VoidCallback? settings}) => showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => ListenableBuilder(
        listenable: Profiles.i,
        builder: (c, _) {
          final s = Profiles.i;
          return SafeArea(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(20, 18, 20, 12),
              child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('Profiles', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
                const SizedBox(height: 12),
                for (var k = 0; k < s.all.length; k++)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: ProfileFace(s.all[k]),
                    title: Text(s.all[k]['name']!, style: const TextStyle(fontWeight: FontWeight.w700)),
                    trailing: k == s.at ? const Icon(Icons.check_rounded, color: Ink2.accent) : null,
                    onTap: () => s.use(k),
                    onLongPress: () => _edit(c, k),
                  ),
                if (settings != null)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: const CircleAvatar(radius: 22, backgroundColor: Colors.white12, child: Icon(Icons.settings_rounded, color: Colors.white)),
                    title: const Text('Settings', style: TextStyle(fontWeight: FontWeight.w700)),
                    onTap: () {
                      Navigator.pop(c);
                      settings();
                    },
                  ),
                const SizedBox(height: 6),
                Wrap(spacing: 10, children: [
                  FilledButton.tonalIcon(onPressed: () => _edit(c, s.at), icon: const Icon(Icons.edit_rounded), label: const Text('Edit profile')),
                  if (s.all.length < Profiles.max)
                    FilledButton.tonalIcon(
                      onPressed: () async {
                        final n = await _name(c, '');
                        if (n != null) await s.add(n);
                      },
                      icon: const Icon(Icons.add_rounded),
                      label: const Text('Add profile'),
                    ),
                ]),
              ]),
            ),
          );
        },
      ),
    );

Future<String?> _name(BuildContext context, String now) {
  final box = TextEditingController(text: now);
  return showDialog<String>(
    context: context,
    builder: (c) => AlertDialog(
      title: const Text('Name'),
      content: TextField(controller: box, autofocus: true),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c), child: const Text('Cancel')),
        TextButton(onPressed: () => Navigator.pop(c, box.text.trim().isEmpty ? null : box.text.trim()), child: const Text('Save')),
      ],
    ),
  );
}

Future<void> _edit(BuildContext context, int k) => showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => ListenableBuilder(
        listenable: Profiles.i,
        builder: (c, _) {
          final p = Profiles.i.all[k];
          return SafeArea(
            child: SizedBox(
              height: MediaQuery.sizeOf(c).height * 0.75,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 18, 20, 12),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    ProfileFace(p, size: 64),
                    const SizedBox(width: 14),
                    Expanded(child: Text(p['name']!, style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w800))),
                    TextButton(
                      onPressed: () async {
                        final n = await _name(c, p['name']!);
                        if (n != null) await Profiles.i.edit(k, name: n);
                      },
                      child: const Text('Rename'),
                    ),
                  ]),
                  // held on a profile: it can go too, never the last (the owner, 2026-12-21)
                  if (Profiles.i.all.length > 1)
                    TextButton.icon(
                      onPressed: () async {
                        final sure = await showDialog<bool>(
                          context: c,
                          builder: (d) => AlertDialog(
                            title: Text('Delete ${p['name']}?'),
                            content: const Text('This profile goes from every device. Your add-ons, lists and everything else stay.'),
                            actions: [
                              TextButton(onPressed: () => Navigator.pop(d, false), child: const Text('Cancel')),
                              TextButton(onPressed: () => Navigator.pop(d, true), child: const Text('Delete', style: TextStyle(color: Colors.redAccent))),
                            ],
                          ),
                        );
                        if (sure != true || !c.mounted) return;
                        Navigator.pop(c);
                        await Profiles.i.remove(k);
                      },
                      icon: const Icon(Icons.delete_outline_rounded, color: Colors.redAccent),
                      label: const Text('Delete profile', style: TextStyle(color: Colors.redAccent)),
                    ),
                  const SizedBox(height: 14),
                  const Text('Choose a picture', style: TextStyle(fontWeight: FontWeight.w700)),
                  const SizedBox(height: 10),
                  Expanded(
                    child: GridView.count(
                      crossAxisCount: 5,
                      mainAxisSpacing: 10,
                      crossAxisSpacing: 10,
                      children: [
                        for (final a in ['', ...profileAvatars])
                          GestureDetector(
                            onTap: () => Profiles.i.edit(k, avatar: a),
                            child: Container(
                              decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: p['avatar'] == a ? Ink2.accent : Colors.transparent, width: 3)),
                              padding: const EdgeInsets.all(2),
                              child: ProfileFace({'name': p['name']!, 'avatar': a}, size: 56),
                            ),
                          ),
                      ],
                    ),
                  ),
                ]),
              ),
            ),
          );
        },
      ),
    );
