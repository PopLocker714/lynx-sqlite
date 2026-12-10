require "json"

package = JSON.parse(File.read(File.join(__dir__, "..", "package.json")))

Pod::Spec.new do |s|
  s.name = "LynxSQLite"
  s.version = package["version"]
  s.summary = package["description"]
  s.homepage = "https://github.com/PopLocker714/lynx-lab"
  s.author = "Lynx Lab"
  s.license = { :type => "MIT", :file => "../LICENSE" }
  # Sparkling installs this development Pod from the local npm archive.
  s.source = { :git => "https://github.com/PopLocker714/lynx-lab.git" }
  s.ios.deployment_target = "12.0"
  s.swift_version = "5.0"
  s.source_files = "src/**/*.swift"
  s.libraries = "sqlite3"
  s.dependency "Lynx"
end
