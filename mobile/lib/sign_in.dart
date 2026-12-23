import 'dart:convert';
import 'dart:math';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/material.dart';
import 'package:http/http.dart' as http;
import 'package:shared_preferences/shared_preferences.dart';
import 'package:url_launcher/url_launcher.dart';

import 'setup_steps.dart';
import 'sync.dart';
import 'ui.dart';

// Signing in to Lumen (the owner, 2026-12-23): Google, Apple, or an email or username with a password, in one
// sheet. Google and Apple go through the Lumen server's own sign-in page in a browser sheet and come back to
// lumen://lumen/auth with a one-time code; the code and a secret kept here (PKCE) are swapped for the session.

const _back = 'lumen://lumen/auth';
const _resetBack = 'lumen://lumen/reset';

String _b64(List<int> b) => base64Url.encode(b).replaceAll('=', '');

/// A new secret for one sign-in, kept until the browser comes back; its hash goes to the server.
Future<String> _challenge() async {
  final r = Random.secure();
  final verifier = _b64(List<int>.generate(48, (_) => r.nextInt(256)));
  (await SharedPreferences.getInstance()).setString('oauth_verifier', verifier);
  final h = await Sha256().hash(utf8.encode(verifier));
  return _b64(h.bytes);
}

/// Opens the Lumen server's page for Google or Apple. Null when it opened.
Future<String?> signInWith(String provider) async {
  final u = Uri.parse('$lumenServer/auth/v1/authorize').replace(queryParameters: {
    'provider': provider,
    'redirect_to': _back,
    'code_challenge': await _challenge(),
    'code_challenge_method': 's256',
  });
  try {
    final ok = await launchUrl(u, mode: LaunchMode.inAppBrowserView);
    return ok ? null : 'Couldn\'t open the sign-in page.';
  } catch (_) {
    return 'Couldn\'t open the sign-in page.';
  }
}

/// The code the browser came back with, swapped for the session. Null when signed in.
Future<String?> finishSignIn(String code) async {
  try {
    await closeInAppWebView();
  } catch (_) {}
  final verifier = (await SharedPreferences.getInstance()).getString('oauth_verifier') ?? '';
  if (code.isEmpty || verifier.isEmpty) return 'That sign-in didn\'t finish. Try again.';
  try {
    final r = await http.post(Uri.parse('$lumenServer/auth/v1/token?grant_type=pkce'),
        headers: {'apikey': lumenKey, 'Content-Type': 'application/json'}, body: jsonEncode({'auth_code': code, 'code_verifier': verifier}));
    if (r.statusCode >= 300) {
      final b = r.body.toLowerCase();
      if (b.contains('provider') && b.contains('not enabled')) return 'That way of signing in isn\'t turned on on the Lumen server yet.';
      return 'The Lumen server didn\'t take that sign-in (${r.statusCode}). Try again.';
    }
    await Account.i.keepSession(jsonDecode(r.body) as Map);
    (await SharedPreferences.getInstance()).remove('oauth_verifier');
    return null;
  } catch (_) {
    return 'Couldn\'t reach the Lumen server. Check the connection.';
  }
}

/// A link to set a new password, sent to the account's email. Null when sent.
Future<String?> sendReset(String email) async {
  if (!email.contains('@')) return 'An account made with a username has no email to send a link to. Make a new one, or sign in with Google or Apple.';
  try {
    final r = await http.post(Uri.parse('$lumenServer/auth/v1/recover').replace(queryParameters: {'redirect_to': _resetBack}),
        headers: {'apikey': lumenKey, 'Content-Type': 'application/json'},
        body: jsonEncode({'email': email.trim().toLowerCase(), 'code_challenge': await _challenge(), 'code_challenge_method': 's256'}));
    if (r.statusCode == 429) return 'Too many tries. Wait a minute and try again.';
    return r.statusCode >= 300 ? 'The Lumen server didn\'t send it (${r.statusCode}). Try again.' : null;
  } catch (_) {
    return 'Couldn\'t reach the Lumen server. Check the connection.';
  }
}

/// The new password, once the reset link signed this phone in.
Future<String?> setPassword(String pass) async {
  if (pass.length < 6) return 'The password needs at least 6 characters.';
  try {
    final r = await http.put(Uri.parse('$lumenServer/auth/v1/user'),
        headers: {'apikey': lumenKey, 'Content-Type': 'application/json', 'Authorization': 'Bearer ${await Account.i.liveToken()}'}, body: jsonEncode({'password': pass}));
    return r.statusCode >= 300 ? 'The Lumen server didn\'t take it (${r.statusCode}). Try again.' : null;
  } catch (_) {
    return 'Couldn\'t reach the Lumen server. Check the connection.';
  }
}

/// Where the browser lands back in Lumen: finishes the sign-in, says how it went, and closes.
class SignInBack extends StatefulWidget {
  final String code;
  final bool reset;
  const SignInBack(this.code, {super.key, this.reset = false});
  @override
  State<SignInBack> createState() => _SignInBackState();
}

class _SignInBackState extends State<SignInBack> {
  String? said;
  bool done = false;
  final pass = TextEditingController();

  @override
  void initState() {
    super.initState();
    finishSignIn(widget.code).then((e) {
      if (!mounted) return;
      setState(() {
        said = e;
        done = true;
      });
      if (e == null && !widget.reset) {
        Account.i.sync();
        // only this page: the sign-in sheet under it closes itself, the first start goes on
        Navigator.of(context).pop();
      }
    });
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisAlignment: MainAxisAlignment.center, children: [
              if (!done) ...[
                const Center(child: CircularProgressIndicator()),
                const SizedBox(height: 16),
                const Text('Signing you in…', textAlign: TextAlign.center, style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
              ] else if (said != null) ...[
                Text(said!, textAlign: TextAlign.center, style: const TextStyle(fontSize: 15)),
                SetupButton('Close', () => Navigator.of(context).pop()),
              ] else ...[
                const SetupTitle('New password', 'Type the password you will use from now on, on every device.'),
                _Field(pass, 'New password', secret: true),
                SetupButton('Save', () async {
                  final e = await setPassword(pass.text);
                  if (!context.mounted) return;
                  if (e != null) return _say(context, e);
                  await Account.i.signIn(Account.i.email, pass.text);
                  Account.i.sync();
                  if (context.mounted) Navigator.of(context).pop();
                }),
              ],
            ]),
          ),
        ),
      );
}

void _say(BuildContext c, String t) => ScaffoldMessenger.of(c).showSnackBar(SnackBar(content: Text(t)));

class _Field extends StatefulWidget {
  final TextEditingController c;
  final String hint;
  final bool secret;
  const _Field(this.c, this.hint, {this.secret = false});
  @override
  State<_Field> createState() => _FieldState();
}

class _FieldState extends State<_Field> {
  bool hide = true;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: TextField(
          controller: widget.c,
          obscureText: widget.secret && hide,
          autocorrect: false,
          enableSuggestions: false,
          keyboardType: widget.secret ? TextInputType.visiblePassword : TextInputType.emailAddress,
          textCapitalization: TextCapitalization.none,
          style: const TextStyle(fontSize: 15),
          decoration: InputDecoration(
            hintText: widget.hint,
            filled: true,
            fillColor: Ink2.card,
            contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(14), borderSide: BorderSide.none),
            suffixIcon: widget.secret
                ? IconButton(icon: Icon(hide ? Icons.visibility_rounded : Icons.visibility_off_rounded, size: 20, color: Ink2.soft), onPressed: () => setState(() => hide = !hide))
                : null,
          ),
        ),
      );
}

/// The sign-in sheet: Lumen's name, Google, Apple, or an email or username with a password; a new account from
/// the same two boxes; a link for a forgotten password.
class SignInPage extends StatefulWidget {
  const SignInPage({super.key});
  @override
  State<SignInPage> createState() => _SignInPageState();
}

class _SignInPageState extends State<SignInPage> {
  final mail = TextEditingController(), pass = TextEditingController();
  bool working = false, make = false;

  @override
  void initState() {
    super.initState();
    Account.i.addListener(_signedIn);
  }

  @override
  void dispose() {
    Account.i.removeListener(_signedIn);
    super.dispose();
  }

  /// Google or Apple came back while this sheet is open: it closes itself.
  void _signedIn() {
    if (Account.i.signedIn && mounted) Navigator.of(context).maybePop();
  }

  Future<void> _go() async {
    if (mail.text.trim().isEmpty || pass.text.isEmpty) return _say(context, 'Type your email or username, and a password.');
    setState(() => working = true);
    final e = make ? await Account.i.signUp(mail.text, pass.text) : await Account.i.signIn(mail.text, pass.text);
    if (!mounted) return;
    setState(() => working = false);
    if (e != null) return _say(context, e);
    Account.i.sync();
  }

  Future<void> _with(String provider) async {
    final e = await signInWith(provider);
    if (e != null && mounted) _say(context, e);
  }

  Future<void> _forgot() async {
    final e = await sendReset(mail.text);
    if (!mounted) return;
    _say(context, e ?? 'A link is on its way to ${mail.text.trim()}. Open it on this phone to set a new password.');
  }

  Widget _wide(String label, Widget icon, VoidCallback go, {bool white = false}) => Padding(
        padding: const EdgeInsets.only(bottom: 10),
        child: SizedBox(
          height: 50,
          child: white
              ? FilledButton.icon(
                  style: FilledButton.styleFrom(backgroundColor: Colors.white, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: go,
                  icon: icon,
                  label: Text(label, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                )
              : OutlinedButton.icon(
                  style: OutlinedButton.styleFrom(
                      foregroundColor: Colors.white, side: const BorderSide(color: Colors.white38), shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                  onPressed: go,
                  icon: icon,
                  label: Text(label, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                ),
        ),
      );

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Ink2.page,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          automaticallyImplyLeading: false,
          actions: [IconButton(onPressed: () => Navigator.of(context).maybePop(), icon: const Icon(Icons.close_rounded))],
        ),
        body: SafeArea(
          child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 480),
              child: ListView(padding: const EdgeInsets.fromLTRB(22, 10, 22, 30), children: [
                const SizedBox(height: 20),
                const LumenMark(),
                const SizedBox(height: 8),
                Text(make ? 'Make your Lumen account: your lists, favorites and settings on every device.' : 'Sign in to bring your lists, favorites and settings to every device.',
                    textAlign: TextAlign.center, style: const TextStyle(color: Ink2.soft, fontSize: 14, height: 1.35)),
                const SizedBox(height: 4),
                const Text('You stay signed in on this phone until you sign out.', textAlign: TextAlign.center, style: TextStyle(color: Ink2.faint, fontSize: 12.5)),
                const SizedBox(height: 22),
                _wide('Continue with Google', const Text('G', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: Color(0xFF4285F4))), () => _with('google'), white: true),
                _wide('Continue with Apple', const Icon(Icons.apple, size: 22), () => _with('apple')),
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 8),
                  child: Row(children: [
                    Expanded(child: Divider(color: Colors.white12)),
                    Padding(padding: EdgeInsets.symmetric(horizontal: 10), child: Text('or', style: TextStyle(color: Ink2.faint))),
                    Expanded(child: Divider(color: Colors.white12)),
                  ]),
                ),
                _Field(mail, 'Email or username'),
                _Field(pass, 'Password', secret: true),
                const SizedBox(height: 4),
                SizedBox(
                  height: 50,
                  child: FilledButton(
                    style: FilledButton.styleFrom(backgroundColor: Ink2.accent, foregroundColor: Colors.black, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
                    onPressed: working ? null : _go,
                    child: working
                        ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.black))
                        : Text(make ? 'Create account' : 'Sign in', style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                  ),
                ),
                const SizedBox(height: 6),
                // side by side, or one under the other when the writing is large
                Wrap(alignment: WrapAlignment.spaceBetween, children: [
                  TextButton(
                    onPressed: () => setState(() => make = !make),
                    child: Text(make ? 'Have an account? Sign in' : 'New here? Create account', style: TextStyle(color: Ink2.accent, fontSize: 13)),
                  ),
                  if (!make) TextButton(onPressed: _forgot, child: const Text('Forgot password?', style: TextStyle(color: Ink2.soft, fontSize: 13))),
                ]),
                const SizedBox(height: 6),
                const Text('A username works too: 3 to 30 letters or numbers, no spaces.', textAlign: TextAlign.center, style: TextStyle(color: Ink2.faint, fontSize: 12)),
              ]),
            ),
          ),
        ),
      );
}
