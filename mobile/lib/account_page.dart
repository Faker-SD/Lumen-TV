import 'package:flutter/material.dart';

import 'clean_start.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';

const _lime = Color(0xFFFF6A3D);

/// Lumen account: make one or sign in, the sync code for the lists, and Sync now.
class AccountPage extends StatefulWidget {
  const AccountPage({super.key});
  @override
  State<AccountPage> createState() => _AccountPageState();
}

class _AccountPageState extends State<AccountPage> {
  final mail = TextEditingController(), pass = TextEditingController(), code = TextEditingController();
  bool working = false, hide = true;

  @override
  void initState() {
    super.initState();
    mail.text = Account.i.username;
    Account.i.code().then((c) {
      if (mounted) setState(() => code.text = c);
    });
  }

  void _say(String t, {bool ok = false}) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        backgroundColor: ok ? const Color(0xFF2E9B4E) : null,
        content: Text(t, style: ok ? const TextStyle(color: Colors.white) : null),
      ));

  Future<void> _go(bool make) async {
    if (mail.text.trim().isEmpty || pass.text.isEmpty) return _say('Type a username and a password.');
    setState(() => working = true);
    final err = make ? await Account.i.signUp(mail.text, pass.text) : await Account.i.signIn(mail.text, pass.text);
    if (!mounted) return;
    setState(() => working = false);
    if (err != null) return _say(err);
    pass.clear();
    _say('Signed in. Syncing…', ok: true);
    _sync();
  }

  /// "Bring everything from…": the devices that kept a copy, a word on what it does, then done.
  Future<void> _takePick() async {
    final cs = Account.i.copies;
    if (cs.isEmpty) return _say('No other device has synced yet with this version. Sync it once, then try again.');
    final pick = await showModalBottomSheet<List<String>>(
      context: context,
      backgroundColor: const Color(0xFF141416),
      builder: (c) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const Padding(
            padding: EdgeInsets.fromLTRB(20, 18, 20, 6),
            child: Text('Sync from…', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
          ),
          for (final d in cs)
            ListTile(
              leading: Icon(d[2] == 'tv' ? Icons.tv_rounded : Icons.phone_iphone_rounded),
              title: Text(d[1]),
              subtitle: Text('Last sync ${_when(int.tryParse(d[3]) ?? 0)}', style: const TextStyle(color: Ink2.soft)),
              onTap: () => Navigator.pop(c, d),
            ),
          const SizedBox(height: 10),
        ]),
      ),
    );
    if (pick == null || !mounted) return;
    final ok = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: Text('Sync from ${pick[1]}?'),
        content: const Text('Continue watching, add-ons, lists, My list, favourites and settings become that device\'s, as it had them at its last sync. '
            'What\'s only on this device goes. Your other devices take it at their next sync.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(c, true), child: const Text('Sync')),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    final err = await Account.i.takeFrom(pick[0]);
    if (!mounted) return;
    _say(err ?? 'Done: this device is the same as ${pick[1]} now.', ok: err == null);
  }

  static String _when(int ms) {
    if (ms <= 0) return '—';
    final d = DateTime.fromMillisecondsSinceEpoch(ms);
    final m = DateTime.now().difference(d).inMinutes;
    if (m < 1) return 'just now';
    if (m < 60) return '$m min ago';
    if (m < 60 * 24) return '${m ~/ 60} h ago';
    return '${d.day}/${d.month}/${d.year}';
  }

  /// Out of the account, and Lumen clean on this phone (the owner, 2026-12-14): asked first.
  Future<void> _signOut() async {
    final yes = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('Sign out of Lumen?'),
        content: const Text('Lumen on this phone starts clean: your profiles, Live TV lists, add-ons, Movies rows, '
            'Continue watching and keys go from here. Sports stays as it is. Everything is still in your Lumen '
            'account and comes back when you sign in again. Downloaded films stay.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
          TextButton(onPressed: () => Navigator.pop(c, true), child: const Text('Sign out', style: TextStyle(color: Color(0xFFFF6B6B)))),
        ],
      ),
    );
    if (yes != true) return;
    await Account.i.signOut();
    await cleanStart();
    if (!mounted) return;
    Navigator.of(context).popUntil((r) => r.isFirst);
  }

  Future<void> _sync() async {
    if (code.text.trim().isNotEmpty) {
      if (code.text.trim().length < 6) return _say('The sync code needs at least 6 characters.');
      await Account.i.setCode(code.text);
    }
    final err = await Account.i.sync();
    if (!mounted) return;
    _say(err ?? 'Success: everything is the same here and on the server${Store.i.lists.isEmpty ? '' : ' · ${Store.i.lists.length} list${Store.i.lists.length == 1 ? '' : 's'}'}.', ok: err == null);
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Account.i,
      builder: (context, _) {
        final a = Account.i;
        return Scaffold(
          backgroundColor: Ink2.bg,
          appBar: AppBar(backgroundColor: Ink2.bg, title: const Text('Lumen account')),
          body: ListView(padding: const EdgeInsets.all(20), children: [
            const Text('One account for your phone, iPad and TV: lists, Continue watching, My list, your keys and Sports stay the same on each.',
                style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 20),
            if (!a.signedIn) ...[
              TextField(controller: mail, autocorrect: false, enableSuggestions: false, textCapitalization: TextCapitalization.none, decoration: const InputDecoration(labelText: 'Username', helperText: '3 to 30 letters or numbers, no spaces')),
              const SizedBox(height: 10),
              TextField(
                controller: pass,
                obscureText: hide,
                autocorrect: false,
                enableSuggestions: false,
                decoration: InputDecoration(
                    labelText: 'Password',
                    suffixIcon: IconButton(icon: Icon(hide ? Icons.visibility_rounded : Icons.visibility_off_rounded), onPressed: () => setState(() => hide = !hide))),
              ),
              const SizedBox(height: 18),
              if (working)
                const Center(child: CircularProgressIndicator())
              else
                Row(children: [
                  Expanded(child: FilledButton(onPressed: () => _go(false), child: const Text('Sign in'))),
                  const SizedBox(width: 12),
                  Expanded(child: OutlinedButton(onPressed: () => _go(true), child: const Text('Create account'))),
                ]),
            ] else ...[
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(color: const Color(0xFF141416), borderRadius: BorderRadius.circular(18)),
                child: Row(children: [
                  const Icon(Icons.verified_user_rounded, color: _lime),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(a.username, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
                      Text(a.lastSync == null ? 'Not synced yet on this device' : 'Synced ${TimeOfDay.fromDateTime(a.lastSync!).format(context)}',
                          style: const TextStyle(color: Ink2.soft)),
                    ]),
                  ),
                ]),
              ),
            ],
            if (a.signedIn) ...[
              const SizedBox(height: 18),
              Text('DEVICES ON THIS ACCOUNT · ${a.devices.length + 1}', style: const TextStyle(color: Colors.white54, letterSpacing: 1.4, fontWeight: FontWeight.w800, fontSize: 12)),
              ListTile(contentPadding: EdgeInsets.zero, leading: const Icon(Icons.phone_iphone_rounded, color: _lime), title: Text('${Account.deviceName} (this one)')),
              for (final d in a.devices)
                ListTile(contentPadding: EdgeInsets.zero, leading: Icon(d[1] == 'tv' ? Icons.tv_rounded : Icons.phone_iphone_rounded, color: _lime), title: Text(d[0])),
              if (a.devices.isEmpty) const Text('Only this one so far. On the TV: Settings → Lumen account, then scan its code with the camera.', style: TextStyle(color: Ink2.soft)),
            ],
            const SizedBox(height: 26),
            const Text('Sync code', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
            const SizedBox(height: 4),
            const Text('Your Live TV lists hold your provider\'s login, so they go locked with this code. The server can\'t read them. '
                'Type the same code on each device. If you forget it, the lists come again from your TV\'s QR.', style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 10),
            TextField(controller: code, autocorrect: false, enableSuggestions: false, decoration: const InputDecoration(labelText: 'At least 6 characters')),
            const SizedBox(height: 20),
            if (a.signedIn) ...[
              a.busy
                  ? const Center(child: CircularProgressIndicator())
                  : FilledButton.icon(onPressed: _sync, icon: const Icon(Icons.sync_rounded), label: const Text('Sync now')),
              const SizedBox(height: 10),
              // another device's things, whole, here (owner, 2026-12-01: choose which one to sync from)
              OutlinedButton.icon(
                onPressed: a.busy ? null : _takePick,
                icon: const Icon(Icons.download_for_offline_outlined),
                label: const Text('Sync from…'),
              ),
              const SizedBox(height: 10),
              TextButton(onPressed: _signOut, child: const Text('Sign out', style: TextStyle(color: Color(0xFFFF6B6B)))),
            ],
          ]),
        );
      },
    );
  }
}
