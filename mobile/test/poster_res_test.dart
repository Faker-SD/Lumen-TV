import 'package:flutter_test/flutter_test.dart';
import 'package:lumen_mobile/net_image.dart';

void main() {
  test('posters asked at the size the screen shows them', () {
    expect(posterRes('https://image.tmdb.org/t/p/w342/a.jpg', 384), 'https://image.tmdb.org/t/p/w500/a.jpg');
    expect(posterRes('https://image.tmdb.org/t/p/w500/a.jpg', 300), 'https://image.tmdb.org/t/p/w500/a.jpg');
    expect(posterRes('https://images.metahub.space/poster/small/tt1/img', 384), 'https://images.metahub.space/poster/large/tt1/img');
    expect(posterRes('https://images.metahub.space/poster/small/tt1/img', 200), 'https://images.metahub.space/poster/medium/tt1/img');
    expect(posterRes('https://x.org/p.jpg', 384), 'https://x.org/p.jpg');
  });
}
