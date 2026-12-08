import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

/// Sports' VPN key (the owner, 2026-12-07, to try): green when a VPN carries Lumen's traffic now, and a press runs
/// the person's own shortcut "VPN on" from Apple's Shortcuts app. iOS lets no app switch on another's VPN, but a
/// shortcut the person made can. Lumen names, recommends and sets up none.
class VpnKey extends StatefulWidget {
  const VpnKey({super.key});
  @override
  State<VpnKey> createState() => _VpnKeyState();
}

/// Whether a VPN carries the traffic now. A tunnel being there isn't enough: a VPN app that keeps its tunnel up
/// while not connected looked on always (the owner's iPhone, 2026-12-07). So a connection is opened to the scores
/// server Sports reads anyway, and closed at once: when it leaves from a tunnel's own address, the VPN carries it.
Future<bool> vpnCarries() async {
  try {
    final all = await NetworkInterface.list(includeLoopback: false, type: InternetAddressType.any);
    // a tunnel's own addresses, IPv4 and IPv6, link-local ones left out (every tunnel has one, connected or not)
    final tunnel = <String>{
      for (final i in all)
        if (RegExp(r'^(utun|ipsec|tun|ppp|wg)').hasMatch(i.name))
          for (final a in i.addresses)
            if (!a.isLinkLocal) a.address,
    };
    if (tunnel.isEmpty) return false;
    final s = await Socket.connect('site.api.espn.com', 443, timeout: const Duration(seconds: 4));
    final from = s.address.address;
    s.destroy();
    // on only when it left from one of them: "not Wi-Fi's" stayed green with the VPN turned off (the owner's
    // iPhone, 2026-12-07), and "a tunnel's IPv4" missed it connected by IPv6
    return tunnel.contains(from);
  } catch (_) {
    return false;
  }
}

class _VpnKeyState extends State<VpnKey> with WidgetsBindingObserver {
  /// The shortcuts the key runs: the person's own, made once in Apple's Shortcuts app. Fixed, nothing to set here.
  /// Green (connected): "VPN off"; else "VPN on" (the owner, 2026-12-07: one key to turn it on and off).
  static const shortcutOn = 'VPN on', shortcutOff = 'VPN off';
  bool on = false;
  Timer? _t;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _look();
    _t = Timer.periodic(const Duration(seconds: 10), (_) => _look());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _t?.cancel();
    super.dispose();
  }

  // back from the Shortcuts app: looked at again at once
  @override
  void didChangeAppLifecycleState(AppLifecycleState s) {
    if (s == AppLifecycleState.resumed) {
      _look();
      // a VPN takes a moment to come up or go: looked at again as it does
      Future.delayed(const Duration(seconds: 3), _look);
      Future.delayed(const Duration(seconds: 8), _look);
    }
  }

  Future<void> _look() async {
    final v = await vpnCarries();
    if (mounted && v != on) setState(() => on = v);
  }

  Future<void> _press() async {
    final name = on ? shortcutOff : shortcutOn;
    final ok = await launchUrl(Uri.parse('shortcuts://run-shortcut?name=${Uri.encodeComponent(name)}'), mode: LaunchMode.externalApplication);
    if (!ok && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The Shortcuts app would not open.')));
    }
  }

  /// Held: what the phone shows, to see why the key is green or grey (the owner's iPhone, 2026-12-07: grey while
  /// connected). On this screen only; nothing is sent anywhere.
  Future<void> _why() async {
    final lines = <String>[];
    try {
      for (final i in await NetworkInterface.list(includeLoopback: false, type: InternetAddressType.any)) {
        lines.add('${i.name}: ${i.addresses.map((a) => a.address).join(', ')}');
      }
      final s = await Socket.connect('site.api.espn.com', 443, timeout: const Duration(seconds: 4));
      lines.add('');
      lines.add('Left from: ${s.address.address}');
      s.destroy();
    } catch (_) {
      lines.add('The check could not connect.');
    }
    if (!mounted) return;
    await showDialog<void>(
      context: context,
      builder: (d) => AlertDialog(
        backgroundColor: const Color(0xFF141416),
        title: Text(on ? 'VPN on' : 'VPN', style: const TextStyle(fontWeight: FontWeight.w800)),
        content: SingleChildScrollView(child: SelectableText(lines.join('\n'), style: const TextStyle(fontSize: 12.5, fontFamily: 'Courier'))),
        actions: [TextButton(onPressed: () => Navigator.pop(d), child: const Text('Close'))],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final c = on ? const Color(0xFF4ADE80) : Colors.white70;
    return TextButton.icon(
      onPressed: _press,
      onLongPress: _why,
      style: TextButton.styleFrom(padding: const EdgeInsets.symmetric(horizontal: 8), minimumSize: const Size(0, 36)),
      icon: Icon(on ? Icons.shield_rounded : Icons.shield_outlined, size: 18, color: c),
      label: Text(on ? 'VPN on' : 'VPN', style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: c)),
    );
  }
}
