Pod::Spec.new do |s|
  s.name             = 'lumen_cast'
  s.version          = '0.0.1'
  s.summary          = "Lumen's AirPlay and Chromecast."
  s.homepage         = 'https://github.com/Faker-SD/lumen-tv'
  s.license          = { :type => 'Proprietary' }
  s.author           = { 'Lumen' => 'lumen@example.invalid' }
  s.source           = { :path => '.' }
  s.source_files     = 'Classes/**/*'
  s.dependency 'Flutter'
  # Google's own Cast SDK, for Chromecast (the owner's OK, 2026-12-08)
  s.dependency 'google-cast-sdk', '~> 4.8.4'
  s.static_framework = true
  s.platform         = :ios, '15.0'
  s.swift_version    = '5.0'
end
