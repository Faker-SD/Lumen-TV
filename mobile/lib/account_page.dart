import 'package:flutter/material.dart';

import 'clean_start.dart';
import 'live_share.dart';
import 'sign_in.dart';
import 'store.dart';
import 'sync.dart';
import 'ui.dart';

Color get _lime => Ink2.accent;

/// Lumen account: make one or sign in, the sync code for the lists, and Sync now.
class AccountPage extends StatefulWidget {
  const AccountPage({super.key});
  @override
  State<AccountPage> createState() => _AccountPageState();
}

class _AccountPageState extends State<AccountPage> {
  final mail = TextEditingController(), pass = TextEditingController();
  bool working = false, hide = true;

  @override
  void initState() {
    super.initState();
    mail.text = Account.i.username;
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
          backgroundColor: Ink2.page,
          appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Lumen account')),
          body: ListView(padding: const EdgeInsets.all(20), children: [
            const Text('One account for your phone, iPad and TV: lists, Continue watching, My list, your keys and Sports stay the same on each.',
                style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 20),
            if (!a.signedIn) ...[
              // Google, Apple, or an email (the owner, 2026-12-23)
              FilledButton.icon(
                onPressed: () => Navigator.of(context).push(MaterialPageRoute(fullscreenDialog: true, builder: (_) => const SignInPage())),
                icon: const Icon(Icons.login_rounded),
                label: const Text('Sign in with Google, Apple or an email'),
              ),
              const SizedBox(height: 18),
              const Text('Or with a username:', style: TextStyle(color: Ink2.soft)),
              const SizedBox(height: 8),
              TextField(controller: mail, autocorrect: false, enableSuggestions: false, textCapitalization: TextCapitalization.none, decoration: const InputDecoration(labelText: 'Email or username')),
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
                  Icon(Icons.verified_user_rounded, color: _lime),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(a.username, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
                      Text(a.lastSync == null ? 'Not synced yet on this device' : 'Synced ${TimeOfDay.fromDateTime(a.lastSync!).format(context)}',
                          style: const TextStyle(color: Ink2.soft)),
                      // how Live TV's sharing last went (favourites, hidden channels, the countries' order); a tap shares now
                      GestureDetector(
                        onTap: LiveShare.i.run,
                        child: ValueListenableBuilder<String>(
                          valueListenable: LiveShare.i.status,
                          builder: (_, v, __) => Text('Live TV shared: ${v.isEmpty ? 'not yet' : v}', style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                        ),
                      ),
                    ]),
                  ),
                ]),
              ),
            ],
            if (a.signedIn) ...[
              const SizedBox(height: 18),
              Text('DEVICES ON THIS ACCOUNT · ${a.devices.length + 1}', style: const TextStyle(color: Colors.white54, letterSpacing: 1.4, fontWeight: FontWeight.w800, fontSize: 12)),
              ListTile(contentPadding: EdgeInsets.zero, leading: Icon(Icons.phone_iphone_rounded, color: _lime), title: Text('${Account.deviceName} (this one)')),
              for (final d in a.devices)
                ListTile(contentPadding: EdgeInsets.zero, leading: Icon(d[1] == 'tv' ? Icons.tv_rounded : Icons.phone_iphone_rounded, color: _lime), title: Text(d[0])),
              if (a.devices.isEmpty) const Text('Only this one so far. On the TV: Settings → Lumen account, then scan its code with the camera.', style: TextStyle(color: Ink2.soft)),
            ],
            const SizedBox(height: 26),
            if (a.signedIn) ...[
              a.busy
                  ? const Center(child: CircularProgressIndicator())
                  : FilledButton.icon(onPressed: _sync, icon: const Icon(Icons.sync_rounded), label: const Text('Sync now')),
              const SizedBox(height: 10),
              TextButton(onPressed: _signOut, child: const Text('Sign out', style: TextStyle(color: Color(0xFFFF6B6B)))),
            ],
          ]),
        );
      },
    );
  }
}
