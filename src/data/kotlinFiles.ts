import mainActivityCode from '../../android-compose/app/src/main/java/com/lanmanager/MainActivity.kt?raw';
import lanScannerCode from '../../android-compose/app/src/main/java/com/lanmanager/network/LanScanner.kt?raw';
import mapScreenCode from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/MapScreen.kt?raw';
import devicesScreenCode from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/DevicesScreen.kt?raw';
import settingsScreenCode from '../../android-compose/app/src/main/java/com/lanmanager/ui/screens/SettingsScreen.kt?raw';

export interface KotlinSourceFile {
  id: string;
  filename: string;
  path: string;
  code: string;
}

export const KOTLIN_SOURCE_FILES: KotlinSourceFile[] = [
  {
    id: 'main',
    filename: 'MainActivity.kt',
    path: 'app/src/main/java/com/lanmanager/MainActivity.kt',
    code: mainActivityCode,
  },
  {
    id: 'scanner',
    filename: 'LanScanner.kt',
    path: 'app/src/main/java/com/lanmanager/network/LanScanner.kt',
    code: lanScannerCode,
  },
  {
    id: 'map',
    filename: 'MapScreen.kt',
    path: 'app/src/main/java/com/lanmanager/ui/screens/MapScreen.kt',
    code: mapScreenCode,
  },
  {
    id: 'devices',
    filename: 'DevicesScreen.kt',
    path: 'app/src/main/java/com/lanmanager/ui/screens/DevicesScreen.kt',
    code: devicesScreenCode,
  },
  {
    id: 'settings',
    filename: 'SettingsScreen.kt',
    path: 'app/src/main/java/com/lanmanager/ui/screens/SettingsScreen.kt',
    code: settingsScreenCode,
  },
];
