import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:url_launcher/url_launcher.dart';

import 'ui.dart';

/// Sports' VPN key (the owner, 2026-12-07, to try). It says whether a VPN looks on, and a press runs a shortcut of
/// the person's own from Apple's Shortcuts app: iOS lets no app switch on another's VPN, but a shortcut the person
/// made can. Lumen names, recommends and sets up none.
class VpnKey extends StatefulWidget {
  const VpnKey({super.key});
  @override
  State<VpnKey> createState() => _VpnKeyState();
}

/// A VPN looks on: a tunnel interface (utun, ipsec, tun, ppp, wg) holding an IPv4 address. iOS keeps a few tunnels
/// of its own, but those carry IPv6 alone; a guess, said as one.
Future<bool> vpnLooksOn() async {
  try {
    final list = await NetworkInterface.list(includeLoopback: false, type: InternetAddressType.IPv4);
    return list.any((i) => RegExp(r'^(utun|ipsec|tun|ppp|wg)').hasMatch(i.name) && i.addresses.isNotEmpty);
  } catch (_) {
    return false;
  }
}

const _shortcutKey = 'vpn_shortcut';

class _VpnKeyState extends State<VpnKey> {
  bool on = false;
  Timer? _t;

  @override
  void initState() {
    super.initState();
    _look();
    _t = Timer.periodic(const Duration(seconds: 3), (_) => _look());
  }

  @override
  void dispose() {
    _t?.cancel();
    super.dispose();
  }

  Future<void> _look() async {
    final v = await vpnLooksOn();
    if (mounted && v != on) setState(() => on = v);
  }

  Future<void> _press({bool change = false}) async {
    final p = await SharedPreferences.getInstance();
    var name = p.getString(_shortcutKey) ?? '';
    if (name.isEmpty || change) {
      if (!mounted) return;
      final got = await _askName(name.isEmpty ? 'VPN on' : name);
      if (got == null || got.trim().isEmpty) return;
      name = got.trim();
      await p.setString(_shortcutKey, name);
      if (change) return;
    }
    final ok = await launchUrl(Uri.parse('shortcuts://run-shortcut?name=${Uri.encodeComponent(name)}'), mode: LaunchMode.externalApplication);
    if (!ok && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The Shortcuts app would not open.')));
    }
  }

  Future<String?> _askName(String now) {
    final c = TextEditingController(text: now);
    return showDialog<String>(
      context: context,
      builder: (d) => AlertDialog(
        backgroundColor: const Color(0xFF141416),
        title: const Text('Turn your VPN on from here', style: TextStyle(fontWeight: FontWeight.w800)),
        content: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text(
            'iPhone lets no app switch on another app\'s VPN. In Apple\'s Shortcuts app, make a shortcut that turns yours on '
            '(your VPN app\'s own action, or Set VPN), and write its name here. The key runs it.',
            style: TextStyle(color: Ink2.soft, fontSize: 13.5),
          ),
          const SizedBox(height: 12),
          TextField(controller: c, autofocus: true, decoration: const InputDecoration(labelText: 'Shortcut name')),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(d), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(d, c.text), child: const Text('Save')),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Tooltip(
        message: 'Hold to change the shortcut',
        child: TextButton.icon(
            onPressed: _press,
            onLongPress: () => _press(change: true),
            style: TextButton.styleFrom(padding: const EdgeInsets.symmetric(horizontal: 8), minimumSize: const Size(0, 36)),
            icon: Icon(on ? Icons.shield_rounded : Icons.shield_outlined, size: 18, color: on ? const Color(0xFF4ADE80) : Colors.white70),
            label: Text(on ? 'VPN on' : 'VPN off',
                style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: on ? const Color(0xFF4ADE80) : Colors.white70)),
        ),
      );
}
