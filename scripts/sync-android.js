const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const distDir = path.join(root, 'client', 'dist');
const fontsDir = path.join(root, 'fonts');
const favIcon = path.join(root, 'client', 'public', 'favicon.png');

const androidAssetsWeb = path.join(root, 'android-app', 'app', 'src', 'main', 'assets', 'web');
const androidAssetsFonts = path.join(root, 'android-app', 'app', 'src', 'main', 'assets', 'fonts');
const androidIcon = path.join(root, 'android-app', 'app', 'src', 'main', 'res', 'mipmap-xxxhdpi', 'ic_launcher.png');

if (!fs.existsSync(path.join(distDir, 'index.html'))) {
  console.error('client/dist belum ada! Jalankan npm run build terlebih dahulu.');
  process.exit(1);
}

fs.rmSync(androidAssetsWeb, { recursive: true, force: true });
fs.mkdirSync(androidAssetsWeb, { recursive: true });
fs.cpSync(distDir, androidAssetsWeb, { recursive: true });

if (fs.existsSync(fontsDir)) {
  fs.rmSync(androidAssetsFonts, { recursive: true, force: true });
  fs.mkdirSync(androidAssetsFonts, { recursive: true });
  fs.cpSync(fontsDir, androidAssetsFonts, { recursive: true });
}

if (fs.existsSync(favIcon)) {
  fs.mkdirSync(path.dirname(androidIcon), { recursive: true });
  fs.copyFileSync(favIcon, androidIcon);
}

console.log('Sync Android assets selesai -> android-app/app/src/main/assets/web & ic_launcher.png');
