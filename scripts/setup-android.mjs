// Creates android/ (first run), applies the neon native layer and syncs the web app. Safe to run again.
import { execSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const run = cmd => execSync(cmd, { stdio: 'inherit' });
const read = f => fs.readFileSync(f, 'utf8');
const pkg = JSON.parse(read('package.json'));

// Bundle the fonts so the app looks right offline.
fs.mkdirSync('www/fonts', { recursive: true });
let css = '';
for (const [family, dir, weights] of [['Concert One', 'concert-one', [400]], ['Fredoka', 'fredoka', [400, 500, 600]]]) {
  for (const w of weights) {
    const file = `${dir}-latin-${w}-normal.woff2`;
    fs.copyFileSync(`node_modules/@fontsource/${dir}/files/${file}`, `www/fonts/${file}`);
    css += `@font-face{font-family:'${family}';font-weight:${w};font-display:swap;src:url(fonts/${file}) format('woff2')}\n`;
  }
}
fs.writeFileSync('www/fonts.css', css);

if (!fs.existsSync('android')) run('npx cap add android');

const main = 'android/app/src/main';
const java = path.join(main, 'java/app/neon/clock');
fs.mkdirSync(java, { recursive: true });
fs.cpSync('native/java', java, { recursive: true });
fs.cpSync('native/res', path.join(main, 'res'), { recursive: true });

// One adaptive icon for light and dark: night overrides stopped the launcher theming it in dark mode.
for (const dir of [path.join(main, 'res'), 'native/res'])
  for (const d of fs.readdirSync(dir)) if (d.startsWith('mipmap-night')) fs.rmSync(path.join(dir, d), { recursive: true, force: true });

// Replace Capacitor's default splash image with a plain black one.
const res = path.join(main, 'res');
for (const d of fs.readdirSync(res)) if (d.startsWith('drawable')) fs.rmSync(path.join(res, d, 'splash.png'), { force: true });
fs.writeFileSync(path.join(res, 'drawable/splash.xml'),
  '<shape xmlns:android="http://schemas.android.com/apk/res/android"><solid android:color="#000000"/></shape>\n');

const manifestFile = path.join(main, 'AndroidManifest.xml');
let manifest = read(manifestFile);
if (!manifest.includes('.AlarmReceiver')) {
  const permissions = ['INTERNET', 'POST_NOTIFICATIONS', 'USE_EXACT_ALARM', 'USE_FULL_SCREEN_INTENT', 'RECEIVE_BOOT_COMPLETED',
    'WAKE_LOCK', 'VIBRATE', 'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MEDIA_PLAYBACK']
    .filter(p => !manifest.includes(`android.permission.${p}"`))
    .map(p => `    <uses-permission android:name="android.permission.${p}" />\n`).join('')
    + '    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" android:maxSdkVersion="32" />\n';
  const components = `
        <receiver android:name=".AlarmReceiver" android:exported="false" />
        <receiver android:name=".BootReceiver" android:exported="false">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
                <action android:name="android.intent.action.TIME_SET" />
                <action android:name="android.intent.action.TIMEZONE_CHANGED" />
                <action android:name="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" />
            </intent-filter>
        </receiver>
        <service android:name=".RingService" android:exported="false" android:foregroundServiceType="mediaPlayback" />
        <activity android:name=".RingActivity" android:exported="false" android:excludeFromRecents="true"
            android:launchMode="singleTop" android:taskAffinity="" android:theme="@android:style/Theme.Material.NoActionBar" />
    `;
  manifest = manifest
    .replace('</application>', components + '</application>')
    .replace('</manifest>', permissions + '</manifest>');
  fs.writeFileSync(manifestFile, manifest);
}

// Predictive back gesture: opt MainActivity in. Other activities keep their own back handling.
manifest = read(manifestFile);
if (!/<activity\b[^>]*android:enableOnBackInvokedCallback=/.test(manifest)) {
  const tag = /<activity\b(?=[^>]*android:name="[^"]*MainActivity")/;
  if (!tag.test(manifest)) throw new Error('MainActivity not found in AndroidManifest.xml');
  fs.writeFileSync(manifestFile, manifest.replace(tag, '<activity android:enableOnBackInvokedCallback="true"'));
}

const gradleFile = 'android/app/build.gradle';
const marker = '// --- neon Clock ---';
const gradle = read(gradleFile).split(marker)[0].trimEnd();
fs.writeFileSync(gradleFile, `${gradle}

${marker}
android {
    defaultConfig {
        minSdkVersion 26
        versionCode ${pkg.versionCode}
        versionName "${pkg.version}"
    }
    signingConfigs {
        neon {
            if (System.getenv("NEON_KEYSTORE")) {
                storeFile file(System.getenv("NEON_KEYSTORE"))
                storePassword System.getenv("NEON_KEYSTORE_PASSWORD")
                keyAlias System.getenv("NEON_KEY_ALIAS") ?: "neon"
                keyPassword System.getenv("NEON_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        debug { applicationIdSuffix ".debug" }
        release { if (System.getenv("NEON_KEYSTORE")) signingConfig signingConfigs.neon }
    }
}
dependencies {
    implementation "androidx.core:core:1.13.1"
    implementation "androidx.activity:activity:1.9.3"
}
`);

run('npx cap sync android');
console.log('\nAndroid project ready in ./android');
