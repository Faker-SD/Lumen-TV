import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'livetv.dart';
import 'store.dart';
import 'ui.dart';

/// Settings → Live TV → Your lists: the lists here, one added on the phone (Xtream or M3U), one taken off.
class ListsPage extends StatelessWidget {
  const ListsPage({super.key});

  Future<void> _remove(BuildContext context, int k) async {
    final l = Store.i.lists[k];
    final yes = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text('Take off "${l['name'] ?? 'this list'}"?'),
        content: const Text('It goes from Live TV on every device on your Lumen account at their next sync. "Undo the last change" brings it back.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Take off')),
        ],
      ),
    );
    if (yes != true) return;
    await Store.i.setLists([...Store.i.lists]..removeAt(k));
    Live.i.load(again: true);
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Store.i,
        builder: (context, _) {
          final ls = Store.i.lists;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Your lists')),
            body: ListView(padding: const EdgeInsets.all(16), children: [
              const Text('The logins are kept in the phone\'s Keychain, and synced locked with your sync code.', style: TextStyle(color: Ink2.soft)),
              const SizedBox(height: 12),
              for (var k = 0; k < ls.length; k++)
                Card(
                  color: const Color(0xFF141416),
                  child: ListTile(
                    leading: Icon('${ls[k]['kind']}' == 'xtream' ? Icons.dns_rounded : Icons.playlist_play_rounded),
                    title: Text('${ls[k]['name'] ?? 'List'}'),
                    subtitle: Text('${ls[k]['kind']}' == 'xtream' ? 'Xtream · ${ls[k]['user'] ?? ''}' : 'M3U playlist', style: const TextStyle(color: Ink2.faint)),
                    onTap: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => AddListPage(editing: k))),
                    trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                      IconButton(icon: const Icon(Icons.edit_rounded), onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => AddListPage(editing: k)))),
                      IconButton(icon: const Icon(Icons.delete_outline_rounded), onPressed: () => _remove(context, k)),
                    ]),
                  ),
                ),
              if (ls.isEmpty) const Padding(padding: EdgeInsets.symmetric(vertical: 10), child: Text('No list on this phone yet.')),
              const SizedBox(height: 10),
              FilledButton.icon(
                onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AddListPage())),
                icon: const Icon(Icons.add_rounded),
                label: const Text('Add a list'),
              ),
              TextButton.icon(
                onPressed: () async {
                  final ok = await Store.i.listsBack();
                  if (ok) Live.i.load(again: true);
                  if (context.mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(ok ? 'The lists are as they were before.' : 'Nothing to bring back.')));
                },
                icon: const Icon(Icons.undo_rounded),
                label: const Text('Undo the last change'),
              ),
            ]),
          );
        },
      );
}

class AddListPage extends StatefulWidget {
  /// The list being changed (its place), or null for a new one.
  final int? editing;
  /// The kind a new one starts on: 'xtream' or 'm3u' (the first start's own buttons, 2026-12-23).
  final String kind;
  const AddListPage({super.key, this.editing, this.kind = 'xtream'});
  @override
  State<AddListPage> createState() => _AddListPageState();
}

class _AddListPageState extends State<AddListPage> {
  String kind = 'xtream';
  final name = TextEditingController(), server = TextEditingController(), user = TextEditingController(), pass = TextEditingController(), url = TextEditingController(), epg = TextEditingController();
  bool busy = false, hide = true;

  @override
  void initState() {
    super.initState();
    kind = widget.kind == 'm3u' ? 'm3u' : 'xtream';
    final k = widget.editing;
    if (k != null && k < Store.i.lists.length) {
      final l = Store.i.lists[k];
      kind = '${l['kind']}' == 'xtream' ? 'xtream' : 'm3u';
      name.text = '${l['name'] ?? ''}';
      epg.text = '${l['epg'] ?? ''}';
      if (kind == 'xtream') {
        server.text = '${l['url'] ?? ''}';
        user.text = '${l['user'] ?? ''}';
        pass.text = '${l['pass'] ?? ''}';
      } else {
        url.text = '${l['url'] ?? ''}';
      }
    }
  }

  /// Tried before it's kept: the server has to answer with the login (Xtream), or the address with a playlist (M3U).
  Future<void> _add() async {
    setState(() => busy = true);
    String? err;
    Map<String, dynamic>? l;
    try {
      if (kind == 'xtream') {
        var base = server.text.trim().replaceAll(RegExp(r'/+$'), '');
        if (!base.startsWith('http')) base = 'http://$base';
        base = base.replaceAll(RegExp(r'/(player_api\.php|get\.php).*$'), '');
        final r = await http
            .get(Uri.parse('$base/player_api.php?username=${Uri.encodeComponent(user.text.trim())}&password=${Uri.encodeComponent(pass.text)}'), headers: const {'User-Agent': liveAgent})
            .timeout(const Duration(seconds: 25));
        final j = jsonDecode(utf8.decode(r.bodyBytes, allowMalformed: true));
        final ok = j is Map && j['user_info'] is Map && '${j['user_info']['auth']}' == '1';
        if (!ok) {
          err = 'The server didn\'t take that username and password.';
        } else {
          l = {'name': name.text.trim().isEmpty ? Uri.parse(base).host : name.text.trim(), 'kind': 'xtream', 'url': base, 'user': user.text.trim(), 'pass': pass.text, 'epg': epg.text.trim()};
        }
      } else {
        final u = url.text.trim();
        final r = await http.get(Uri.parse(u), headers: const {'User-Agent': liveAgent}).timeout(const Duration(seconds: 40));
        final head = utf8.decode(r.bodyBytes.take(2000).toList(), allowMalformed: true);
        if (r.statusCode != 200 || !head.contains('#EXT')) {
          err = 'That address didn\'t answer with a playlist (${r.statusCode}).';
        } else {
          l = {'name': name.text.trim().isEmpty ? (Uri.tryParse(u)?.host ?? 'Playlist') : name.text.trim(), 'kind': 'm3u', 'url': u, 'user': '', 'pass': '', 'epg': epg.text.trim()};
        }
      }
    } catch (_) {
      // in plain words: the error can quote the address with the login
      err = 'Couldn\'t reach it. Check the address and the phone\'s connection.';
    }
    if (!mounted) return;
    setState(() => busy = false);
    if (err != null || l == null) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err ?? 'That didn\'t work.')));
      return;
    }
    if (widget.editing != null) {
      await Store.i.editList(widget.editing!, l);
    } else {
      await Store.i.setLists([...Store.i.lists, l]);
    }
    Live.i.load(again: true);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(widget.editing != null ? 'Saved. Live TV is reading its channels again.' : 'Added. Live TV is reading its channels.')));
    Navigator.pop(context);
  }

  /// A label over a rounded box, as the reference app's form (the owner, 2026-12-23).
  Widget _box(String label, TextEditingController c, String hint, {bool secret = false, TextInputType? type}) => Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 0, 4, 6),
            child: Text(label.toUpperCase(), style: const TextStyle(color: Ink2.soft, fontSize: 11.5, fontWeight: FontWeight.w700, letterSpacing: 1.2)),
          ),
          TextField(
            controller: c,
            autocorrect: false,
            enableSuggestions: false,
            obscureText: secret && hide,
            keyboardType: type,
            style: const TextStyle(fontSize: 15),
            decoration: InputDecoration(
              hintText: hint,
              filled: true,
              fillColor: Ink2.card,
              contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
              border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
              suffixIcon: secret
                  ? IconButton(icon: Icon(hide ? Icons.visibility_rounded : Icons.visibility_off_rounded, size: 20, color: Ink2.soft), onPressed: () => setState(() => hide = !hide))
                  : null,
            ),
          ),
        ]),
      );

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(backgroundColor: Ink2.bar, title: Text(widget.editing != null ? 'Edit the list' : kind == 'xtream' ? 'Xtream Codes' : 'M3U playlist')),
        body: ListView(padding: const EdgeInsets.fromLTRB(18, 6, 18, 30), children: [
          Padding(
            padding: const EdgeInsets.only(bottom: 16),
            child: Text(kind == 'xtream' ? 'Type the connection details from your provider.' : 'Paste the link to your playlist from your provider.',
                style: const TextStyle(color: Ink2.soft, fontSize: 14)),
          ),
          _box('Playlist name', name, 'My provider'),
          if (kind == 'xtream') ...[
            _box('Server URL', server, 'http://example.com:8080', type: TextInputType.url),
            _box('Username', user, 'username'),
            _box('Password', pass, 'password', secret: true),
          ] else
            _box('Playlist URL', url, 'http://…/playlist.m3u', type: TextInputType.url),
          _box('Guide address (optional)', epg, 'http://…/epg.xml', type: TextInputType.url),
          const SizedBox(height: 6),
          SizedBox(
            height: 50,
            child: FilledButton(
              style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
              onPressed: busy ? null : _add,
              child: busy
                  ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.black))
                  : Text(widget.editing != null ? 'Save' : 'Connect', style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
            ),
          ),
          const Padding(
            padding: EdgeInsets.fromLTRB(4, 12, 4, 0),
            child: Text('Your password stays on this phone, locked in its Keychain.', style: TextStyle(color: Ink2.faint, fontSize: 12.5)),
          ),
        ]),
      );
}
