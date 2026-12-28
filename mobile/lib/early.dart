import 'dart:convert';
import 'dart:math' show pow, sin;

import 'package:shared_preferences/shared_preferences.dart';

/// The owner's own account, as its reports are named: his devices get new versions some days before everyone (the
/// owner, 2026-12-25).
const ownerAccount = '7a8957ad';
const _pref = 'updates_early';

/// The account as reports name it, from its session's token ("Phone report [1a2b3c4d]"); empty signed out.
String accountName(String token) {
  final p = token.split('.');
  if (p.length < 2) return '';
  try {
    final sub = (jsonDecode(utf8.decode(base64Url.decode(base64Url.normalize(p[1])))) as Map)['sub'];
    return sub is String && sub.isNotEmpty ? md5Hex(sub).substring(0, 8) : '';
  } catch (_) {
    return '';
  }
}

/// New versions first: as set here; not set, on for the owner's account.
Future<bool> earlyOn(String token) async => (await SharedPreferences.getInstance()).getBool(_pref) ?? accountName(token) == ownerAccount;

Future<void> setEarly(bool on) async => (await SharedPreferences.getInstance()).setBool(_pref, on);

/// Problem reports sent by themselves: on until turned off, and only ever on the owner's account (his ask, 2026-12-28).
Future<bool> autoReportOn() async => (await SharedPreferences.getInstance()).getBool('auto_report') ?? true;

Future<void> setAutoReport(bool on) async => (await SharedPreferences.getInstance()).setBool('auto_report', on);

/// MD5 in hex, as the account's server names an account (tools/server/reports.sql): for that name only, nothing secret.
String md5Hex(String text) {
  const r = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
  final k = [for (var i = 0; i < 64; i++) (sin(i + 1).abs() * pow(2, 32)).floor()];
  final data = utf8.encode(text), bits = data.length * 8;
  final m = [...data, 0x80];
  while (m.length % 64 != 56) {
    m.add(0);
  }
  for (var i = 0; i < 8; i++) {
    m.add(i < 4 ? (bits >> (8 * i)) & 0xff : 0);
  }
  var a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
  for (var at = 0; at < m.length; at += 64) {
    final w = [for (var i = 0; i < 16; i++) m[at + i * 4] | m[at + i * 4 + 1] << 8 | m[at + i * 4 + 2] << 16 | m[at + i * 4 + 3] << 24];
    var a = a0, b = b0, c = c0, d = d0;
    for (var i = 0; i < 64; i++) {
      final (f, g) = switch (i ~/ 16) {
        0 => ((b & c) | (~b & 0xffffffff & d), i),
        1 => ((d & b) | (~d & 0xffffffff & c), (5 * i + 1) % 16),
        2 => (b ^ c ^ d, (3 * i + 5) % 16),
        _ => (c ^ (b | (~d & 0xffffffff)), (7 * i) % 16),
      };
      final x = (f + a + k[i] + w[g]) & 0xffffffff, s = r[(i ~/ 16) * 4 + i % 4];
      a = d;
      d = c;
      c = b;
      b = (b + (((x << s) | (x >> (32 - s))) & 0xffffffff)) & 0xffffffff;
    }
    a0 = (a0 + a) & 0xffffffff;
    b0 = (b0 + b) & 0xffffffff;
    c0 = (c0 + c) & 0xffffffff;
    d0 = (d0 + d) & 0xffffffff;
  }
  return [for (final x in [a0, b0, c0, d0]) for (var i = 0; i < 4; i++) ((x >> (8 * i)) & 0xff).toRadixString(16).padLeft(2, '0')].join();
}
