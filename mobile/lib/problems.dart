import 'dart:io';
import 'dart:ui' show PlatformDispatcher;

import 'package:flutter/material.dart';
import 'package:path_provider/path_provider.dart';
import 'package:url_launcher/url_launcher.dart';

import 'account_page.dart';
import 'play_log.dart';
import 'report_issue.dart';
import 'sync.dart' show Account;
import 'ui.dart';
import 'update.dart' show version;

/// What went wrong on this phone, kept on it and cleaned of links and logins as it's written, to be sent when its
/// owner says so (the owner, 2026-12-25: Send report in all three apps). Nothing is sent by itself.
class Problems extends ChangeNotifier {
  Problems._();
  static final Problems i = Problems._();
  static const _most = 40, _mark = '\n\u001e\n';

  /// The newest first.
  final List<String> all = [];
  final _last = <String, DateTime>{};

  /// Those that are errors of Lumen's own, not a video's server that didn't answer.
  List<String> get real => [for (final x in all) if (!x.split('\n').first.contains('  player  ')) x];
  File? _file;
  Future<void> _writing = Future.value();

  /// Errors noted from here on; the ones kept, read.
  Future<void> start() async {
    final was = FlutterError.onError;
    FlutterError.onError = (d) {
      note('screen', d.exception, d.stack);
      was?.call(d);
    };
    PlatformDispatcher.instance.onError = (e, s) {
      note('app', e, s);
      return false;
    };
    try {
      final log = File('${(await getApplicationSupportDirectory()).path}/plays.log');
      var kept = await log.exists() ? await log.readAsString() : '';
      PlayLog.i
        ..read = (() => kept)
        ..write = (t) {
          kept = t;
          _writing = _writing.then((_) => log.writeAsString(t)).then((_) {}, onError: (_) {});
        };
      final f = File('${(await getApplicationSupportDirectory()).path}/problems.log');
      if (await f.exists()) all.addAll((await f.readAsString()).split(_mark).where((x) => x.trim().isNotEmpty));
      if (all.length > _most) all.removeRange(_most, all.length);
      _file = f;
      notifyListeners();
    } catch (_) {
      // no file: kept while Lumen is open
    }
  }

  /// One thing that went wrong; the same one at most every ten minutes.
  void note(String where, Object error, [StackTrace? stack]) {
    try {
      final said = '$error', now = DateTime.now();
      // no internet is no fault of Lumen's
      if (error is SocketException) return;
      final key = '$where|${error.runtimeType}|${cleanReport(said.split('\n').first)}';
      final last = _last[key];
      if (last != null && now.difference(last).inMinutes < 10) return;
      _last[key] = now;
      final lines = '${stack ?? ''}'.split('\n').where((l) => l.trim().isNotEmpty).take(6).join('\n');
      all.insert(0, cleanReport('${'$now'.substring(0, 19)}  $where  (Lumen $version)\n${said.length > 500 ? '${said.substring(0, 500)}…' : said}${lines.isEmpty ? '' : '\n$lines'}'));
      if (all.length > _most) all.removeLast();
      _save();
    } catch (_) {
      // a note of a problem never makes another
    }
  }

  /// Those sent go from the list, so the next ones seen are new (the owner, 2026-12-26: two old ones looked like two
  /// more); what was noted while the report was on its way stays.
  void sent(List<String> went) {
    final gone = went.toSet();
    all.removeWhere(gone.contains);
    _save();
  }

  Future<void> clear() async {
    all.clear();
    _last.clear();
    _save();
  }

  void _save() {
    WidgetsBinding.instance.addPostFrameCallback((_) => notifyListeners());
    final f = _file, text = all.join(_mark);
    if (f != null) _writing = _writing.then((_) => f.writeAsString(text)).then((_) {}, onError: (_) {});
  }

  String get about => 'Lumen Mobile $version\n${Platform.isIOS ? 'iOS' : Platform.operatingSystem} ${Platform.operatingSystemVersion}'
      '${PlayLog.i.summary.isEmpty ? '' : '\nHow things played, two weeks:\n${PlayLog.i.summary}'}';
}

/// "Didn't work" in the player (the owner, 2026-12-25): [now] and [more] sent with the report, asked first, as anyone
/// can read it.
Future<void> didntWork(BuildContext context, String now, List<String> more) async {
  final tell = ScaffoldMessenger.maybeOf(context);
  if (!Account.i.signedIn) {
    tell?.showSnackBar(const SnackBar(content: Text('To send a report, sign in with your Lumen account, in Settings.')));
    return;
  }
  final yes = await showDialog<bool>(
    context: context,
    builder: (c) => AlertDialog(
      title: const Text('Didn\'t work?'),
      content: const Text('Send Lumen\'s developer what was happening just now? It says which add-on, how it opened and what failed, never what you were watching. Anyone can read it on GitHub.'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(c, false), child: const Text('Cancel')),
        FilledButton(onPressed: () => Navigator.pop(c, true), child: const Text('Send report')),
      ],
    ),
  );
  if (yes != true) return;
  final went = List.of(Problems.i.all);
  final w = reportWords(
      version: version.replaceFirst('mobile-', ''), said: 'didn\'t work, $now', about: Problems.i.about, parts: ['DIDN\'T WORK, just now\n${more.join('\n')}', ...went]);
  final ok = await Account.i.sendReport(w.title, w.body);
  if (ok) Problems.i.sent(went);
  tell?.showSnackBar(SnackBar(content: Text(ok ? 'Report sent. Thank you.' : 'It couldn\'t be sent. Try again in a while.')));
}

/// Settings → Problem reports: say what went wrong, see what was noted, and Send report.
class ProblemsPage extends StatefulWidget {
  const ProblemsPage({super.key});
  @override
  State<ProblemsPage> createState() => _ProblemsPageState();
}

class _ProblemsPageState extends State<ProblemsPage> {
  final _said = TextEditingController();

  @override
  void dispose() {
    _said.dispose();
    super.dispose();
  }

  bool _going = false, _failed = false;

  Future<void> _send() async {
    setState(() {
      _going = true;
      _failed = false;
    });
    final went = List.of(Problems.i.all);
    final w = reportWords(version: version.replaceFirst('mobile-', ''), said: _said.text, about: Problems.i.about, parts: went);
    final ok = await Account.i.sendReport(w.title, w.body);
    if (ok) Problems.i.sent(went);
    if (!mounted) return;
    setState(() {
      _going = false;
      _failed = !ok;
      if (ok) _said.clear();
    });
    if (ok) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Report sent. Thank you.')));
  }

  /// The way round when the account's server doesn't take it: GitHub, with one's own login.
  Future<void> _github() async {
    final u = reportIssue(app: 'Phone', version: version.replaceFirst('mobile-', ''), said: _said.text, about: Problems.i.about, parts: Problems.i.all);
    final ok = await launchUrl(u, mode: LaunchMode.externalApplication).catchError((_) => false);
    if (!ok && mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('GitHub couldn\'t be opened on this phone.')));
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([Problems.i, Account.i]),
        builder: (context, _) {
          // Lumen's own errors only: a source that didn't open and was passed over goes in the report, not in sight
          // (the owner, 2026-12-25: a list of things that aren't problems frightens people)
          final all = Problems.i.real;
          return Scaffold(
            backgroundColor: Ink2.page,
            appBar: AppBar(backgroundColor: Ink2.bar, title: const Text('Problem reports')),
            body: SafeArea(
              child: ListView(padding: const EdgeInsets.fromLTRB(16, 12, 16, 40), children: [
                if (!Account.i.signedIn) ...[
                  const Padding(
                    padding: EdgeInsets.fromLTRB(4, 4, 4, 14),
                    child: Text('To send a report, sign in with your Lumen account.', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
                  ),
                  FilledButton(
                    style: FilledButton.styleFrom(backgroundColor: Ink2.accent, padding: const EdgeInsets.symmetric(vertical: 15), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                    onPressed: () => Navigator.of(context).push(MaterialPageRoute(builder: (_) => const AccountPage())),
                    child: const Text('Sign in', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
                  ),
                ] else ...[
                TextField(
                  controller: _said,
                  minLines: 3,
                  maxLines: 8,
                  maxLength: 600,
                  textCapitalization: TextCapitalization.sentences,
                  decoration: InputDecoration(
                    hintText: 'What went wrong? Where were you, what did you press?',
                    filled: true,
                    fillColor: Ink2.card,
                    border: OutlineInputBorder(borderRadius: BorderRadius.circular(16), borderSide: BorderSide.none),
                  ),
                ),
                const SizedBox(height: 6),
                FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: Ink2.accent, padding: const EdgeInsets.symmetric(vertical: 15), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: _going ? null : _send,
                  icon: const Icon(Icons.send_rounded),
                  label: Text(_going ? 'Sending…' : 'Send report', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16)),
                ),
                if (_failed)
                  Padding(
                    padding: const EdgeInsets.only(top: 10),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                      const Text('It couldn\'t be sent. Try again in a while.', textAlign: TextAlign.center),
                      TextButton(onPressed: _github, child: Text('Send it on GitHub instead', style: TextStyle(color: Ink2.accent))),
                    ]),
                  ),
                const Padding(
                  padding: EdgeInsets.fromLTRB(4, 10, 4, 0),
                  child: Text('It goes straight to Lumen\'s developer. Anyone can read it on GitHub; links, servers, e-mails and keys are taken out.',
                      style: TextStyle(color: Ink2.soft, fontSize: 13)),
                ),
                ],
                const SizedBox(height: 22),
                Text(all.isEmpty ? 'Nothing noted lately.' : 'Noted on this phone', style: const TextStyle(fontWeight: FontWeight.w600)),
                const SizedBox(height: 8),
                for (final p in all)
                  Container(
                    margin: const EdgeInsets.only(bottom: 8),
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(color: Ink2.card, borderRadius: BorderRadius.circular(14)),
                    child: Text(p, maxLines: 6, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Ink2.soft, fontSize: 12.5)),
                  ),
                if (all.isNotEmpty) TextButton(onPressed: Problems.i.clear, child: Text('Clear them', style: TextStyle(color: Ink2.accent))),
              ]),
            ),
          );
        },
      );
}
