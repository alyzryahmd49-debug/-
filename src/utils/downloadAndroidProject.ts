import JSZip from 'jszip';

import settingsGradle from '../../android-compose/settings.gradle.kts?raw';
import rootBuildGradle from '../../android-compose/build.gradle.kts?raw';
import gradleProperties from '../../android-compose/gradle.properties?raw';
import readmeMd from '../../android-compose/README.md?raw';
import appBuildGradle from '../../android-compose/app/build.gradle.kts?raw';
import androidManifest from '../../android-compose/app/src/main/AndroidManifest.xml?raw';
import stringsXml from '../../android-compose/app/src/main/res/values/strings.xml?raw';
import mainActivityKt from '../../android-compose/app/src/main/java/com/lanmanager/MainActivity.kt?raw';
import mockDataKt from '../../android-compose/app/src/main/java/com/lanmanager/model/MockData.kt?raw';
import lanScannerKt from '../../android-compose/app/src/main/java/com/lanmanager/network/LanScanner.kt?raw';
import dashboardScreenKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/DashboardScreen.kt?raw';
import devicesScreenKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/DevicesScreen.kt?raw';
import loginScreenKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/LoginScreen.kt?raw';
import mapScreenKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/MapScreen.kt?raw';
import settingsScreenKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/SettingsScreen.kt?raw';
import themeKt from '../../android-compose/app/src/main/java/com/lanmanager/ui/theme/Theme.kt?raw';
import localStorageKt from '../../android-compose/app/src/main/java/com/lanmanager/data/LocalStorage.kt?raw';
import proguardRules from '../../android-compose/app/proguard-rules.pro?raw';
import buildApkWorkflow from '../../android-compose/.github/workflows/build-apk.yml?raw';

export async function downloadAndroidComposeProject(): Promise<void> {
  const zip = new JSZip();
  const root = zip.folder('LanManager-Android-Compose');
  if (!root) {
    throw new Error('تعذر إنشاء أرشيف المشروع');
  }

  root.file('.github/workflows/build-apk.yml', buildApkWorkflow);
  root.file('settings.gradle.kts', settingsGradle);
  root.file('build.gradle.kts', rootBuildGradle);
  root.file('gradle.properties', gradleProperties);
  root.file('README.md', readmeMd);
  root.file('app/build.gradle.kts', appBuildGradle);
  root.file('app/proguard-rules.pro', proguardRules);
  root.file('app/src/main/AndroidManifest.xml', androidManifest);
  root.file('app/src/main/res/values/strings.xml', stringsXml);
  root.file('app/src/main/java/com/lanmanager/MainActivity.kt', mainActivityKt);
  root.file('app/src/main/java/com/lanmanager/data/LocalStorage.kt', localStorageKt);
  root.file('app/src/main/java/com/lanmanager/model/MockData.kt', mockDataKt);
  root.file('app/src/main/java/com/lanmanager/network/LanScanner.kt', lanScannerKt);
  root.file('app/src/main/java/com/lanmanager/ui/screens/DashboardScreen.kt', dashboardScreenKt);
  root.file('app/src/main/java/com/lanmanager/ui/screens/DevicesScreen.kt', devicesScreenKt);
  root.file('app/src/main/java/com/lanmanager/ui/screens/LoginScreen.kt', loginScreenKt);
  root.file('app/src/main/java/com/lanmanager/ui/screens/MapScreen.kt', mapScreenKt);
  root.file('app/src/main/java/com/lanmanager/ui/screens/SettingsScreen.kt', settingsScreenKt);
  root.file('app/src/main/java/com/lanmanager/ui/theme/Theme.kt', themeKt);

  const blob = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = 'LanManager-Android-Compose.zip';
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
