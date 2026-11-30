import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// The app's own switches (Settings): kept on the phone.
class AppPrefs extends ChangeNotifier {
  AppPrefs._();
  static final AppPrefs i = AppPrefs._();
  SharedPreferences? _p;

  /// The owner's own YouTube Data API key, for a finished game's highlights; '' for none.
  String youtubeKey = '';
  /// The owner's own OMDb key, for Rotten Tomatoes and Metacritic on a film's page; '' for none.
  String omdbKey = '';
  bool liveScores = true, clock12 = true, adult = false, showMovies = true, guide = true;

  Future<void> load() async {
    final p = _p = await SharedPreferences.getInstance();
    liveScores = p.getBool('live_scores') ?? true;
    clock12 = p.getBool('clock12') ?? true;
    adult = p.getBool('adult') ?? false;
    showMovies = p.getBool('show_movies') ?? true;
    guide = p.getBool('guide') ?? true;
    youtubeKey = p.getString('youtube_key') ?? '';
    omdbKey = p.getString('omdb_key') ?? '';
  }

  Future<void> setOmdbKey(String k) async {
    omdbKey = k.trim();
    await (_p ?? await SharedPreferences.getInstance()).setString('omdb_key', omdbKey);
    notifyListeners();
  }

  Future<void> setYoutubeKey(String k) async {
    youtubeKey = k.trim();
    await (_p ?? await SharedPreferences.getInstance()).setString('youtube_key', youtubeKey);
    notifyListeners();
  }

  Future<void> set(String key, bool v) async {
    switch (key) {
      case 'live_scores':
        liveScores = v;
      case 'clock12':
        clock12 = v;
      case 'adult':
        adult = v;
      case 'show_movies':
        showMovies = v;
      case 'guide':
        guide = v;
    }
    await (_p ?? await SharedPreferences.getInstance()).setBool(key, v);
    notifyListeners();
  }
}

/// "9:00 PM", or "21:00" with the 24-hour clock.
String timeOf(int ms) {
  final d = DateTime.fromMillisecondsSinceEpoch(ms);
  final m = '${d.minute}'.padLeft(2, '0');
  if (!AppPrefs.i.clock12) return '${'${d.hour}'.padLeft(2, '0')}:$m';
  final h = d.hour % 12 == 0 ? 12 : d.hour % 12;
  return '$h:$m ${d.hour < 12 ? 'AM' : 'PM'}';
}
