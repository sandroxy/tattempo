require 'json'
package = JSON.parse(File.read(File.join(__dir__, 'package.json')))
Pod::Spec.new do |s|
  s.name = 'TattempoReactNative'
  s.version = package.fetch('version')
  s.summary = package.fetch('description')
  s.homepage = 'https://github.com/sandroxy/tattempo'
  s.license = 'UNLICENSED'
  s.authors = 'Tattempo contributors'
  s.source = { :git => package.dig('repository', 'url') }
  s.platform = :ios, '15.1'
  s.swift_version = '5.9'
  s.source_files = 'ios/**/*.{swift,mm}'
  s.frameworks = 'CoreHaptics', 'UIKit'
  install_modules_dependencies(s)
end
