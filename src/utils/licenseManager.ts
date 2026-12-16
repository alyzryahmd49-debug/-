export interface LicenseStatus {
  isLicensed: boolean;
  isTrialActive: boolean;
  remainingDays: number;
  remainingHours: number;
  isTampered: boolean;
  licensedPhone: string | null;
  deviceId: string;
}

const TRIAL_DURATION_MS = 3 * 24 * 60 * 60 * 1000; // 3 Days in milliseconds
const KEY_FIRST_RUN = 'lan_license_first_run_ms';
const KEY_LAST_VERIFIED = 'lan_license_last_verified_ms';
const KEY_IS_ACTIVATED = 'lan_license_is_activated';
const KEY_PHONE = 'lan_license_phone';
const KEY_DEVICE_ID = 'lan_license_device_id';
const KEY_HARDWARE_ID = 'lan_hardware_unique_id';

export function getDeviceId(): string {
  try {
    let id = localStorage.getItem(KEY_HARDWARE_ID);
    if (!id) {
      id = 'DEV-' + Math.random().toString(36).substring(2, 10).toUpperCase() + '-' + Date.now().toString(36).toUpperCase();
      localStorage.setItem(KEY_HARDWARE_ID, id);
    }
    return id;
  } catch {
    return 'DEV-WEB-PREVIEW';
  }
}

/**
 * Algorithm requested:
 * Code = (Phone * 3) + 1234
 */
export function calculateActivationCode(phone: string): string | null {
  const digits = phone.replace(/\D/g, '');
  if (!digits) return null;
  const num = parseInt(digits, 10);
  if (isNaN(num)) return null;
  const code = (BigInt(digits) * 3n) + 1234n;
  return code.toString();
}

export function checkLicenseStatus(): LicenseStatus {
  try {
    const currentDeviceId = getDeviceId();
    const isActivated = localStorage.getItem(KEY_IS_ACTIVATED) === 'true';
    const storedPhone = localStorage.getItem(KEY_PHONE);
    const storedDeviceId = localStorage.getItem(KEY_DEVICE_ID);

    // 1. Anti-Piracy Check if activated
    if (isActivated) {
      if (storedDeviceId && storedDeviceId !== currentDeviceId) {
        return {
          isLicensed: false,
          isTrialActive: false,
          remainingDays: 0,
          remainingHours: 0,
          isTampered: true,
          licensedPhone: storedPhone,
          deviceId: currentDeviceId,
        };
      }
      return {
        isLicensed: true,
        isTrialActive: false,
        remainingDays: 0,
        remainingHours: 0,
        isTampered: false,
        licensedPhone: storedPhone,
        deviceId: currentDeviceId,
      };
    }

    // 2. 3-Day Trial Period Check
    const now = Date.now();
    let firstRun = parseInt(localStorage.getItem(KEY_FIRST_RUN) || '0', 10);
    const lastVerified = parseInt(localStorage.getItem(KEY_LAST_VERIFIED) || '0', 10);

    if (!firstRun) {
      firstRun = now;
      localStorage.setItem(KEY_FIRST_RUN, firstRun.toString());
      localStorage.setItem(KEY_LAST_VERIFIED, now.toString());
    }

    // Anti-clock-tampering check
    let isTampered = false;
    if (lastVerified && now < lastVerified - 60000) {
      isTampered = true;
    } else {
      localStorage.setItem(KEY_LAST_VERIFIED, now.toString());
    }

    if (isTampered) {
      return {
        isLicensed: false,
        isTrialActive: false,
        remainingDays: 0,
        remainingHours: 0,
        isTampered: true,
        licensedPhone: null,
        deviceId: currentDeviceId,
      };
    }

    const elapsed = now - firstRun;
    if (elapsed < TRIAL_DURATION_MS) {
      const remainingMs = TRIAL_DURATION_MS - elapsed;
      const remainingHours = Math.floor(remainingMs / (1000 * 60 * 60));
      const remainingDays = Math.floor(remainingHours / 24) + 1;
      return {
        isLicensed: false,
        isTrialActive: true,
        remainingDays,
        remainingHours,
        isTampered: false,
        licensedPhone: null,
        deviceId: currentDeviceId,
      };
    }

    return {
      isLicensed: false,
      isTrialActive: false,
      remainingDays: 0,
      remainingHours: 0,
      isTampered: false,
      licensedPhone: null,
      deviceId: currentDeviceId,
    };
  } catch {
    return {
      isLicensed: true,
      isTrialActive: false,
      remainingDays: 0,
      remainingHours: 0,
      isTampered: false,
      licensedPhone: null,
      deviceId: 'FALLBACK',
    };
  }
}

export function activateLicense(phone: string, inputCode: string): { success: boolean; message: string } {
  const digits = phone.replace(/\D/g, '');
  const code = inputCode.trim();

  if (digits.length < 6) {
    return { success: false, message: 'يرجى إدخال رقم هاتف صالح' };
  }

  const expected = calculateActivationCode(digits);
  if (!expected || code !== expected) {
    return { success: false, message: 'كود غير صحيح' };
  }

  const currentDeviceId = getDeviceId();
  localStorage.setItem(KEY_IS_ACTIVATED, 'true');
  localStorage.setItem(KEY_PHONE, digits);
  localStorage.setItem(KEY_DEVICE_ID, currentDeviceId);

  return { success: true, message: 'تم تفعيل الترخيص بنجاح!' };
}

export function resetLicense(): void {
  localStorage.removeItem(KEY_IS_ACTIVATED);
  localStorage.removeItem(KEY_PHONE);
  localStorage.removeItem(KEY_DEVICE_ID);
}
