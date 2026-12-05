Pod::Spec.new do |s|
  s.name             = 'lumen_folder'
  s.version          = '0.0.1'
  s.summary          = "Lumen's download folder on a drive, picked once."
  s.homepage         = 'https://github.com/Faker-SD/lumen-tv'
  s.license          = { :type => 'Proprietary' }
  s.author           = { 'Lumen' => 'lumen@example.invalid' }
  s.source           = { :path => '.' }
  s.source_files     = 'Classes/**/*'
  s.dependency 'Flutter'
  s.platform         = :ios, '14.0'
  s.swift_version    = '5.0'
end
