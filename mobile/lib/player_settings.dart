import 'package:flutter/material.dart';

import 'play_prefs.dart';
import 'subs_settings.dart';

/// The player's own settings, from a key on its bar (the owner, 2026-12-23: as the other app keeps them in its
/// player): the Player, Audio and Subtitles settings, opened over the film without leaving it.
Future<void> showPlayerSettings(BuildContext context) => showModalBottomSheet<void>(
      context: context,
      backgroundColor: const Color(0xF0141416),
      isScrollControlled: true,
      shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      builder: (c) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(8, 14, 8, 10),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(16, 0, 16, 8),
              child: Text('Player settings', style: TextStyle(fontSize: 19, fontWeight: FontWeight.w600)),
            ),
            for (final (icon, name, note, page) in <(IconData, String, String, Widget)>[
              (Icons.smart_display_rounded, 'Player', 'Next episode, still watching, skip step, intro and outro, buttons', const PlayerSettingsPage()),
              (Icons.multitrack_audio_rounded, 'Audio', 'Preferred languages, night mode', const AudioSettingsPage()),
              (Icons.closed_caption_rounded, 'Subtitles', 'Language, size, colour, background, position', const SubtitlesSettingsPage()),
            ])
              ListTile(
                leading: Icon(icon, color: Colors.white),
                title: Text(name),
                subtitle: Text(note, style: const TextStyle(color: Colors.white60)),
                trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white54),
                onTap: () {
                  Navigator.of(c).pop();
                  Navigator.of(context).push(MaterialPageRoute(builder: (_) => page));
                },
              ),
          ]),
        ),
      ),
    );
