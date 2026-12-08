import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:url_launcher/url_launcher.dart';

/// Sports' VPN key (the owner, 2026-12-07): it runs the person's own shortcuts from Apple's Shortcuts app, "VPN on"
/// and "VPN off" by turns, and is green after "VPN on". iOS lets no app switch on another's VPN (a shortcut the
/// person made can), and no app can see whether one is connected: the phone shows the same either way (the owner's
/// iPhone, 2026-12-07). So the colour is what was last done from here. Lumen names, recommends and sets up none.
class VpnKey extends StatefulWidget {
  const VpnKey({super.key});
  @override
  State<VpnKey> createState() => _VpnKeyState();
}

class _VpnKeyState extends State<VpnKey> {
  static const shortcutOn = 'VPN on', shortcutOff = 'VPN off', _last = 'vpn_last_on';
  bool on = false;

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((p) {
      if (mounted) setState(() => on = p.getBool(_last) ?? false);
    });
  }

  Future<void> _set(bool v) async {
    setState(() => on = v);
    await (await SharedPreferences.getInstance()).setBool(_last, v);
  }

  /// A press: the other one of the two shortcuts, and the colour with it.
  Future<void> _press() async {
    final turnOn = !on;
    final name = turnOn ? shortcutOn : shortcutOff;
    final ok = await launchUrl(Uri.parse('shortcuts://run-shortcut?name=${Uri.encodeComponent(name)}'), mode: LaunchMode.externalApplication);
    if (!mounted) return;
    if (ok) {
      await _set(turnOn);
    } else {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The Shortcuts app would not open.')));
    }
  }

  /// Held: only the colour changes, for a VPN turned on or off in its own app.
  Future<void> _flip() async {
    await _set(!on);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(
        content: Text(on ? 'Marked as on. The next press runs "VPN off".' : 'Marked as off. The next press runs "VPN on".'),
        duration: const Duration(seconds: 3)));
  }

  @override
  Widget build(BuildContext context) {
    final c = on ? const Color(0xFF4ADE80) : Colors.white70;
    // a pill, as in the owner's picture (2026-12-07)
    return GestureDetector(
      onTap: _press,
      onLongPress: _flip,
      child: Container(
        height: 30,
        padding: const EdgeInsets.symmetric(horizontal: 11),
        decoration: BoxDecoration(
          color: Colors.white.withValues(alpha: 0.04),
          borderRadius: BorderRadius.circular(16),
          border: Border.all(color: on ? c.withValues(alpha: 0.7) : Colors.white24),
        ),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          Icon(on ? Icons.shield_rounded : Icons.shield_outlined, size: 15, color: c),
          const SizedBox(width: 6),
          Text(on ? 'VPN on' : 'VPN', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600, color: c)),
        ]),
      ),
    );
  }
}
