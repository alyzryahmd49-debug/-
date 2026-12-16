import React, { useEffect, useState } from 'react';
import {
  APIProvider,
  AdvancedMarker,
  InfoWindow,
  Map as GoogleMapView,
  Pin,
  useAdvancedMarkerRef,
  useMap,
} from '@vis.gl/react-google-maps';
import { AlertTriangle, ArrowLeft, Crosshair, LocateFixed, MapPin, Save } from 'lucide-react';
import { NetworkDevice, UserRole } from '../data/mockNetwork';

interface MapScreenProps {
  devices: NetworkDevice[];
  focusedDeviceId: string;
  mapsApiKey: string;
  role: UserRole;
  isMikroTikConfigured: boolean;
  onSelectDevice: (deviceId: string) => void;
  onUpdateDeviceLocation: (deviceId: string, lat: number, lng: number) => void;
  onNavigateSettings: () => void;
}

interface DeviceMarkerItemProps {
  device: NetworkDevice;
  isSelected: boolean;
  onSelect: (deviceId: string) => void;
}

const DeviceMarkerItem: React.FC<DeviceMarkerItemProps> = ({
  device,
  isSelected,
  onSelect,
}) => {
  const [markerRef, marker] = useAdvancedMarkerRef();
  const isOnline = device.status === 'online';

  return (
    <>
      <AdvancedMarker
        ref={markerRef}
        position={{ lat: device.lat, lng: device.lng }}
        onClick={() => onSelect(device.id)}
        title={`${device.name} (${device.ip})`}
      >
        <Pin
          background={isOnline ? (isSelected ? '#1D4ED8' : '#059669') : '#DC2626'}
          borderColor={isOnline ? '#064E3B' : '#7F1D1D'}
          glyphColor="#FFFFFF"
          scale={isSelected ? 1.25 : 1.0}
        />
      </AdvancedMarker>

      {isSelected && marker && (
        <InfoWindow
          anchor={marker}
          maxWidth={240}
          onCloseClick={() => onSelect('')}
        >
          <div className="text-right p-1 font-sans" dir="rtl">
            <p className="font-bold text-slate-900 text-sm">{device.name}</p>
            <p className="text-xs text-slate-600 mt-0.5">{device.role}</p>
            <p className="text-xs font-mono text-slate-700 mt-1" dir="ltr">
              {device.ip} · {device.mac}
            </p>
            <p
              className={`text-xs font-semibold mt-1 ${
                isOnline ? 'text-emerald-700' : 'text-rose-600'
              }`}
            >
              {isOnline ? 'متصل' : 'غير متصل'}
            </p>
          </div>
        </InfoWindow>
      )}
    </>
  );
};

const MapPanController: React.FC<{ lat: number; lng: number }> = ({ lat, lng }) => {
  const map = useMap();
  useEffect(() => {
    if (map && Number.isFinite(lat) && Number.isFinite(lng)) {
      map.panTo({ lat, lng });
    }
  }, [map, lat, lng]);
  return null;
};

export const MapScreen: React.FC<MapScreenProps> = ({
  devices,
  focusedDeviceId,
  mapsApiKey,
  role,
  isMikroTikConfigured,
  onSelectDevice,
  onUpdateDeviceLocation,
  onNavigateSettings,
}) => {
  const activeDevice =
    devices.find((d) => d.id === focusedDeviceId) ?? devices[0];

  const [showAllMarkers, setShowAllMarkers] = useState(true);
  const [infoDeviceId, setInfoDeviceId] = useState<string>(activeDevice?.id ?? '');
  const [customLat, setCustomLat] = useState<string>(String(activeDevice?.lat ?? 31.9539));
  const [customLng, setCustomLng] = useState<string>(String(activeDevice?.lng ?? 35.9106));
  const [geoMessage, setGeoMessage] = useState<string | null>(null);
  const [mapLoadError, setMapLoadError] = useState(false);

  useEffect(() => {
    if (activeDevice) {
      setInfoDeviceId(activeDevice.id);
      setCustomLat(String(activeDevice.lat));
      setCustomLng(String(activeDevice.lng));
    }
  }, [activeDevice?.id, activeDevice?.lat, activeDevice?.lng]);

  const handleUseCurrentGps = () => {
    if (!navigator.geolocation) {
      setGeoMessage('المتصفح لا يدعم تحديد الموقع الجغرافي');
      return;
    }
    setGeoMessage('جارٍ تحديد موقعك الحقيقي...');
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        const lat = Number(pos.coords.latitude.toFixed(6));
        const lng = Number(pos.coords.longitude.toFixed(6));
        setCustomLat(String(lat));
        setCustomLng(String(lng));
        if (activeDevice) {
          onUpdateDeviceLocation(activeDevice.id, lat, lng);
          setGeoMessage(`تم تحديث موقع ${activeDevice.name} إلى موقعك الحقيقي`);
        } else {
          setGeoMessage('تم التقاط إحداثيات موقعك الحالي في الحقول أدناه');
        }
      },
      () => {
        setGeoMessage('تعذر الوصول إلى GPS — يمكنك إدخال الإحداثيات يدوياً');
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  };

  const handleSaveCustomCoords = (e: React.FormEvent) => {
    e.preventDefault();
    const lat = Number(customLat);
    const lng = Number(customLng);
    if (!Number.isFinite(lat) || !Number.isFinite(lng) || !activeDevice) {
      setGeoMessage('يرجى إدخال إحداثيات صحيحة (خط عرض وخط طول صحيحين)');
      return;
    }
    onUpdateDeviceLocation(activeDevice.id, lat, lng);
    setGeoMessage(`تم حفظ وتثبيت إحداثيات الجهاز ${activeDevice.name} على الخريطة بنجاح`);
  };

  const visibleDevices = showAllMarkers
    ? devices
    : activeDevice
    ? [activeDevice]
    : [];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl sm:text-2xl font-bold text-slate-900 dark:text-slate-100">
            خريطة الشبكة (Google Maps)
          </h2>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            عرض المواقع الجغرافية الحقيقية لأجهزة MikroTik عبر خرائط Google التفاعلية
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setShowAllMarkers((v) => !v)}
            disabled={devices.length === 0}
            className="min-h-[44px] px-3.5 py-2 rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-200 text-xs sm:text-sm font-medium whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-50"
          >
            {showAllMarkers ? 'عرض الجهاز المحدد فقط' : 'عرض جميع الأجهزة'}
          </button>

          <button
            type="button"
            onClick={handleUseCurrentGps}
            className="min-h-[44px] px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs sm:text-sm font-semibold inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 cursor-pointer"
          >
            <LocateFixed className="w-4 h-4" />
            <span>موقعي الحقيقي (GPS)</span>
          </button>
        </div>
      </div>

      {/* Compact Warning Notice */}
      {!isMikroTikConfigured && (
        <div className="bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/50 rounded-xl px-3.5 py-2 flex items-center justify-between gap-3 text-xs text-amber-800 dark:text-amber-200">
          <div className="flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
            <span>الرجاء تكوين إعدادات راوتر MikroTik لظهور الأجهزة على الخريطة الجغرافية</span>
          </div>
          <button
            type="button"
            onClick={onNavigateSettings}
            className="text-xs font-bold text-amber-700 dark:text-amber-400 hover:underline shrink-0 cursor-pointer"
          >
            الإعدادات &larr;
          </button>
        </div>
      )}

      {/* Specific Device & Coordinates Bar (Requirement 4: Manual Latitude / Longitude Input) */}
      <form
        onSubmit={handleSaveCustomCoords}
        className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 grid grid-cols-1 sm:grid-cols-4 gap-3 items-end"
      >
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            الجهاز المحدد على الخريطة
          </label>
          <select
            value={activeDevice?.id ?? ''}
            disabled={devices.length === 0}
            onChange={(e) => {
              onSelectDevice(e.target.value);
              setInfoDeviceId(e.target.value);
            }}
            className="w-full h-11 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm text-slate-900 dark:text-slate-100 disabled:opacity-50"
          >
            {devices.length === 0 ? (
              <option value="">لا توجد أجهزة متصلة بالراوتر</option>
            ) : (
              devices.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.name} ({d.ip})
                </option>
              ))
            )}
          </select>
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            خط العرض (Latitude)
          </label>
          <input
            type="text"
            dir="ltr"
            disabled={!activeDevice}
            value={customLat}
            onChange={(e) => setCustomLat(e.target.value)}
            className="w-full h-11 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono tabular-nums text-slate-900 dark:text-slate-100 disabled:opacity-50"
          />
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            خط الطول (Longitude)
          </label>
          <input
            type="text"
            dir="ltr"
            disabled={!activeDevice}
            value={customLng}
            onChange={(e) => setCustomLng(e.target.value)}
            className="w-full h-11 px-3 rounded-xl bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 text-sm font-mono tabular-nums text-slate-900 dark:text-slate-100 disabled:opacity-50"
          />
        </div>

        <button
          type="submit"
          disabled={!activeDevice}
          className="h-11 px-4 rounded-xl bg-slate-900 hover:bg-slate-800 dark:bg-slate-100 dark:hover:bg-white text-white dark:text-slate-900 text-sm font-semibold inline-flex items-center justify-center gap-1.5 disabled:opacity-45 cursor-pointer shadow-xs"
        >
          <Save className="w-4 h-4" />
          <span>تثبيت موقع الجهاز</span>
        </button>
      </form>

      {geoMessage && (
        <p role="status" className="text-xs sm:text-sm font-medium text-blue-600 dark:text-blue-400">
          {geoMessage}
        </p>
      )}

      {/* Real Google Maps Container (Explicit height required per CF2) */}
      <div className="relative h-[460px] sm:h-[540px] w-full rounded-3xl overflow-hidden border border-slate-200 dark:border-slate-800 bg-slate-100 dark:bg-slate-900">
        {mapsApiKey && !mapLoadError ? (
          <APIProvider
            apiKey={mapsApiKey}
            libraries={['marker']}
            language="ar"
            region="JO"
            onError={() => setMapLoadError(true)}
          >
            <GoogleMapView
              mapId="DEMO_MAP_ID"
              internalUsageAttributionIds={['gmp_mcp_codeassist_v1_aistudio']}
              defaultCenter={{
                lat: activeDevice?.lat || 31.9539,
                lng: activeDevice?.lng || 35.9106,
              }}
              defaultZoom={16}
              gestureHandling="greedy"
              style={{ width: '100%', height: '100%' }}
              onClick={(ev) => {
                if (role === 'admin' && ev.detail.latLng) {
                  setCustomLat(ev.detail.latLng.lat.toFixed(6));
                  setCustomLng(ev.detail.latLng.lng.toFixed(6));
                  setGeoMessage('تم التقاط الإحداثيات من الخريطة — اضغط "تثبيت موقع الجهاز" للحفظ');
                }
              }}
            >
              <MapPanController
                lat={Number(customLat) || activeDevice?.lat || 31.9539}
                lng={Number(customLng) || activeDevice?.lng || 35.9106}
              />
              {visibleDevices.map((device) => (
                <DeviceMarkerItem
                  key={device.id}
                  device={device}
                  isSelected={infoDeviceId === device.id}
                  onSelect={(id) => {
                    setInfoDeviceId(id);
                    if (id) onSelectDevice(id);
                  }}
                />
              ))}
            </GoogleMapView>
          </APIProvider>
        ) : (
          <div className="h-full w-full flex flex-col items-center justify-center p-6 text-center">
            <MapPin className="w-8 h-8 text-blue-600 dark:text-blue-400 mb-3" />
            <p className="text-sm font-semibold text-slate-800 dark:text-slate-200">
              {mapLoadError
                ? 'تعذر تحميل خريطة Google Maps حالياً'
                : 'جارٍ تهيئة خريطة Google Maps الحقيقية...'}
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 max-w-md">
              تحقق من الاتصال بالإنترنت ومن إعداد مفتاح Google Maps API وصلاحياته.
            </p>
          </div>
        )}
      </div>

      {/* Selected Device Summary Bar */}
      {activeDevice && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-blue-600/10 dark:bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
              <Crosshair className="w-5 h-5" />
            </div>
            <div>
              <p className="text-sm font-bold text-slate-900 dark:text-slate-100">
                {activeDevice.name} · {activeDevice.role}
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                {activeDevice.location}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-4 text-xs font-mono tabular-nums text-slate-700 dark:text-slate-300" dir="ltr">
            <span>{activeDevice.ip}</span>
            <span>·</span>
            <span>{activeDevice.lat.toFixed(4)}, {activeDevice.lng.toFixed(4)}</span>
          </div>
        </div>
      )}
    </div>
  );
};
