const { withAppBuildGradle } = require('expo/config-plugins')
module.exports = function withTattempo(config) {
  return withAppBuildGradle(config, (result) => {
    const gradle = result.modResults
    if (gradle.language !== 'groovy') throw new Error('Tattempo expects the Expo Groovy template')
    const marker = '// Tattempo local Android dependency'
    if (!gradle.contents.includes(marker)) {
      gradle.contents += `
${marker}
android.defaultConfig.minSdkVersion(Math.max(26, rootProject.ext.minSdkVersion as int))
dependencies {
    def resolver = ["node", "--print", "require.resolve('@sandrox/tattempo/package.json')"].execute(null, rootDir.parentFile)
    def path = resolver.text.trim()
    if (resolver.waitFor() != 0 || !path) throw new GradleException("Missing Tattempo module")
    def library = new File(new File(path).parentFile, "android/libs/tattempo.aar")
    if (!library.isFile()) throw new GradleException("Missing Tattempo AAR")
    implementation files(library)
}
`
    }
    return result
  })
}
