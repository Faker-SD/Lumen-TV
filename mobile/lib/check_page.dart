import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;

import 'addons.dart';
import 'check_up.dart';
import 'livetv.dart' show liveAgent;
import 'store.dart';
import 'sync.dart';
import 'ui.dart';

/// One of Your lists asked once, with its own login, as Live TV asks it.
Future<CheckLine> checkList(Map<String, dynamic> l, {http.Client? client}) async {
  final name = '${l['name'] ?? 'List'}', c = client ?? http.Client();
  const as = {'User-Agent': liveAgent};
  try {
    if ('${l['kind']}' == 'xtream') {
      final r = await c
          .get(Uri.parse('${l['url']}/player_api.php?username=${Uri.encodeComponent('${l['user']}')}&password=${Uri.encodeComponent('${l['pass']}')}'), headers: as)
          .timeout(const Duration(seconds: 20));
      if (r.statusCode >= 300) return checkListCode(name, r.statusCode);
      final j = jsonDecode(utf8.decode(r.bodyBytes, allowMalformed: true));
      return checkXtream(name, j is Map ? j['user_info'] : null, DateTime.now());
    }
    // its answer's code is enough: the list itself can be tens of megabytes
    final r = await c.send(http.Request('GET', Uri.parse('${l['url']}'))..headers.addAll(as)).timeout(const Duration(seconds: 20));
    r.stream.listen((_) {}, onError: (_) {}).cancel();
    return checkListCode(name, r.statusCode);
  } catch (_) {
    return checkListCode(name, 0); // never the error: it can quote the address with the login
  } finally {
    if (client == null) c.close();
  }
}

Future<CheckLine> _addon(Addon a) async {
  final name = a.quietNow ? (Uri.tryParse(a.url)?.host ?? 'An add-on') : a.name;
  final now = await readAddon(a.url);
  return now == null
      ? CheckLine(CheckHow.bad, CheckKind.addon, name, 'Not answering. Its link may have expired: open it in Add-ons')
      : CheckLine(CheckHow.ok, CheckKind.addon, now.name, checkOk);
}

Future<CheckLine> _account() async {
  const name = 'Lumen account';
  if (!Account.i.signedIn) return const CheckLine(CheckHow.warn, CheckKind.account, name, 'Not signed in');
  return await Account.i.answers()
      ? const CheckLine(CheckHow.ok, CheckKind.account, name, checkOk)
      : const CheckLine(CheckHow.bad, CheckKind.account, name, 'Didn\'t answer, or needs signing in again');
}

/// Settings → Check Lumen: what's failing, the internet, a list, an add-on or the account.
class CheckPage extends StatefulWidget {
  const CheckPage({super.key});
  @override
  State<CheckPage> createState() => _CheckPageState();
}

class _CheckPageState extends State<CheckPage> {
  final _lines = <CheckLine>[];
  bool _over = false;

  @override
  void initState() {
    super.initState();
    _run();
  }

  Future<void> _run() async {
    setState(() {
      _lines.clear();
      _over = false;
    });
    await checkAll(
      net: () => checkNet(const ['https://github.com/Faker-SD/lumen-tv', '$lumenServer/auth/v1/health']),
      ask: [
        _account,
        for (final l in Store.i.lists) () => checkList(l),
        for (final a in Store.i.addons) () => _addon(a),
      ],
      told: (l) {
        if (mounted) setState(() => _lines.add(l));
      },
    );
    if (mounted) setState(() => _over = true);
  }

  @override
  Widget build(BuildContext context) {
    final bad = _lines.any((l) => l.how == CheckHow.bad);
    return Scaffold(
      backgroundColor: Ink2.page,
      appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Check Lumen')),
      body: SafeArea(
        child: ListView(padding: const EdgeInsets.fromLTRB(16, 16, 16, 40), children: [
          Text(_over ? checkSum(_lines) : 'Checking…', style: TextStyle(fontSize: 24, fontWeight: FontWeight.w700, color: _over && !bad ? const Color(0xFF7BD88F) : Colors.white)),
          const SizedBox(height: 14),
          for (final l in _lines)
            ListTile(
              contentPadding: const EdgeInsets.symmetric(horizontal: 4),
              leading: Icon(
                switch (l.how) { CheckHow.ok => Icons.check_circle_rounded, CheckHow.warn => Icons.error_outline_rounded, CheckHow.bad => Icons.cancel_rounded },
                color: switch (l.how) { CheckHow.ok => const Color(0xFF7BD88F), CheckHow.warn => Colors.orangeAccent, CheckHow.bad => const Color(0xFFE5707E) },
              ),
              title: Text(l.name, style: const TextStyle(fontWeight: FontWeight.w600)),
              subtitle: Text(l.said, style: const TextStyle(color: Ink2.soft)),
            ),
          const SizedBox(height: 16),
          if (_over) OutlinedButton(onPressed: _run, child: const Text('Check again')) else const Center(child: CircularProgressIndicator()),
        ]),
      ),
    );
  }
}
