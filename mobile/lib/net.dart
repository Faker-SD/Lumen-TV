import 'dart:async';
import 'dart:io';

/// Whether the phone has internet, and Lumen's own requests stopped at once when it hasn't.
///
/// With no internet (aeroplane mode) each request's name lookup sat waiting, and enough of them (posters,
/// add-ons, scores) filled the threads the phone's file reading also uses: a downloaded film never got as far
/// as being looked at (the owner, 2026-12-04). So with no internet a request fails straight away instead.
class Net {
  static bool offline = false;
  static Timer? _again;

  /// Asked without a name lookup: a connection to a numbered address, nothing sent over it.
  /// Run when the internet comes back after none (what was read while offline is read again).
  static final List<void Function()> onBack = [];

  static Future<bool> check() async {
    for (final ip in const ['1.1.1.1', '8.8.8.8']) {
      try {
        final s = await Socket.connect(ip, 443, timeout: const Duration(milliseconds: 1500));
        s.destroy();
        final was = offline;
        offline = false;
        _every();
        if (was) {
          for (final f in [...onBack]) {
            try {
              f();
            } catch (_) {}
          }
        }
        return true;
      } catch (_) {}
    }
    offline = true;
    _every();
    return false;
  }

  // every 10 s while there's none (so Lumen notices it's back), every minute while there is
  static void _every() {
    _again?.cancel();
    _again = Timer(Duration(seconds: offline ? 10 : 60), check);
  }

  /// Every request made in Dart (the add-ons, posters, scores, the account, a watch party) goes through this.
  static void install() => HttpOverrides.global = _Overrides();
}

class _Overrides extends HttpOverrides {
  @override
  HttpClient createHttpClient(SecurityContext? context) {
    final c = super.createHttpClient(context);
    c.connectionFactory = (Uri url, String? proxyHost, int? proxyPort) {
      if (Net.offline) return Future.error(const SocketException('No internet'));
      if (proxyHost != null && proxyPort != null) return Socket.startConnect(proxyHost, proxyPort);
      final port = url.hasPort ? url.port : (url.scheme == 'https' || url.scheme == 'wss' ? 443 : 80);
      if (url.scheme == 'https' || url.scheme == 'wss') {
        return SecureSocket.startConnect(url.host, port, context: context);
      }
      return Socket.startConnect(url.host, port);
    };
    return c;
  }
}
