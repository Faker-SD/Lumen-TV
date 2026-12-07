import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

/// Sports' VPN key (the owner, 2026-12-07, to try): a press runs the person's own shortcut "VPN on" from Apple's
/// Shortcuts app. iOS lets no app switch on another's VPN, but a shortcut the person made can. Lumen names,
/// recommends and sets up none.
class VpnKey extends StatefulWidget {
  const VpnKey({super.key});
  @override
  State<VpnKey> createState() => _VpnKeyState();
}

class _VpnKeyState extends State<VpnKey> {
  /// The shortcut the key runs: the person's own, made once in Apple's Shortcuts app with their VPN app's Connect
  /// action. Fixed, nothing to name or set here (the owner, 2026-12-07).
  static const shortcut = 'VPN on';

  Future<void> _press() async {
    final ok = await launchUrl(Uri.parse('shortcuts://run-shortcut?name=${Uri.encodeComponent(shortcut)}'), mode: LaunchMode.externalApplication);
    if (!ok && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The Shortcuts app would not open.')));
    }
  }

  // No "on" or "off": a VPN app that keeps its tunnel up while not connected looked on always (the owner's
  // iPhone, 2026-12-07).
  @override
  Widget build(BuildContext context) => TextButton.icon(
        onPressed: _press,
        style: TextButton.styleFrom(padding: const EdgeInsets.symmetric(horizontal: 8), minimumSize: const Size(0, 36)),
        icon: const Icon(Icons.shield_outlined, size: 18, color: Colors.white70),
        label: const Text('VPN', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: Colors.white70)),
      );
}
