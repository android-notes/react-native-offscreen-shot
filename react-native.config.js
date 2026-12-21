module.exports = {
  dependency: {
    platforms: {
      android: {
        sourceDir: './android',
        packageImportPath: 'import com.offscreenshot.OffscreenShotPackage;',
        packageInstance: 'new OffscreenShotPackage()',
      },
      ios: null,
    },
  },
};
