import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:mobile_scanner/mobile_scanner.dart';

import 'account_page.dart';
import 'sync.dart';
import 'ui.dart';

/// The camera, till it sees the TV's account code (Settings → Lumen account on the TV).
class ScanTvPage extends StatefulWidget {
  const ScanTvPage({super.key});
  @override
  State<ScanTvPage> createState() => _ScanTvPageState();
}

class _ScanTvPageState extends State<ScanTvPage> {
  bool done = false;
  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Colors.black,
        appBar: AppBar(backgroundColor: Colors.black, title: const Text('Scan the code on your TV')),
        body: MobileScanner(onDetect: (cap) {
          if (done) return;
          for (final b in cap.barcodes) {
            final v = b.rawValue ?? '';
            if (v.startsWith('lumen://') && v.contains('tv=')) {
              done = true;
              final u = Uri.parse(v);
              Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => PairPage(u.queryParameters['tv'] ?? '', u.queryParameters['name'] ?? 'your TV')));
              return;
            }
            // the TV's newer code: its own page on the Wi-Fi (…/account), which this app signs in from too
            if (v.startsWith('http://') && v.endsWith('/account')) {
              done = true;
              final u = Uri.parse(v);
              final tv = '${u.host}:${u.port}${u.path.substring(0, u.path.length - '/account'.length)}';
              Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => PairPage(tv, 'your TV')));
              return;
            }
          }
        }),
      );
}

/// Signs the TV in to this phone's account: the username, password and sync code go to the TV on the same Wi-Fi,
/// to the page it has open for this (its code in the address), and the TV signs itself in.
class PairPage extends StatefulWidget {
  final String tv, name;
  const PairPage(this.tv, this.name, {super.key});
  @override
  State<PairPage> createState() => _PairPageState();
}

class _PairPageState extends State<PairPage> {
  final pass = TextEditingController();
  bool needPass = false, busy = false, done = false;
  String? said;

  @override
  void initState() {
    super.initState();
    Account.i.password().then((p) {
      if (!mounted) return;
      setState(() => needPass = p == null || p.isEmpty);
      if (!needPass && Account.i.signedIn) _send();
    });
  }

  Future<void> _send() async {
    if (!Account.i.signedIn) return;
    setState(() {
      busy = true;
      said = null;
    });
    final pw = needPass ? pass.text : (await Account.i.password() ?? '');
    final code = await Account.i.code();
    try {
      final r = await http
          .post(Uri.parse('http://${widget.tv}/pair'),
              headers: {'Content-Type': 'application/json', 'X-Aura': '1'}, body: jsonEncode({'user': Account.i.username, 'pass': pw, 'code': code}))
          .timeout(const Duration(seconds: 15));
      final ok = r.statusCode == 200 && (jsonDecode(r.body) as Map)['ok'] == true;
      setState(() {
        done = ok;
        said = ok ? 'Sent. ${widget.name} is signing in and syncing; it says when it\'s done.' : 'The TV didn\'t take it. Open Settings → Lumen account on the TV again and scan its new code.';
      });
      if (ok) Future.delayed(const Duration(seconds: 6), Account.i.sync);
    } catch (_) {
      setState(() => said = 'Couldn\'t reach the TV. Is the phone on the same Wi-Fi, with the TV\'s Lumen account page open?');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Sign in your TV')),
        body: ListView(padding: const EdgeInsets.all(22), children: [
          Icon(done ? Icons.check_circle_rounded : Icons.tv_rounded, size: 64, color: done ? const Color(0xFF4ADE80) : Colors.white70),
          const SizedBox(height: 14),
          Text(widget.name, textAlign: TextAlign.center, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
          const SizedBox(height: 14),
          if (!Account.i.signedIn) ...[
            const Text('Sign in on this phone first; then scan the TV\'s code again.', textAlign: TextAlign.center, style: TextStyle(color: Ink2.soft)),
            const SizedBox(height: 14),
            FilledButton(onPressed: () => Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const AccountPage())), child: const Text('Sign in')),
          ] else ...[
            Text('Signs ${widget.name} in as ${Account.i.username}, with the same lists, Continue watching and settings.', textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft)),
            if (needPass) ...[
              const SizedBox(height: 14),
              TextField(controller: pass, obscureText: true, autocorrect: false, enableSuggestions: false, decoration: const InputDecoration(labelText: 'Your Lumen password (once)')),
            ],
            const SizedBox(height: 18),
            if (busy) const Center(child: CircularProgressIndicator()) else if (!done) FilledButton(onPressed: _send, child: const Text('Sign in the TV')),
          ],
          if (said != null) Padding(padding: const EdgeInsets.only(top: 16), child: Text(said!, textAlign: TextAlign.center)),
        ]),
      );
}
