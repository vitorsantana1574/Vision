package com.nightcapture.lab;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.FeatureInfo;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraExtensionCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.MandatoryStreamCombination;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.graphics.ImageFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.PowerManager;
import android.util.Range;
import android.util.Size;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * This inventory contains what the Android HAL advertises. A reported feature
 * is NOT proof that it operates correctly on the user's Redmi 15C.
 */
final class Diagnostic {
    private Diagnostic() { }
    static Object readable(Object o) {
        if (o == null) return JSONObject.NULL;
        if (o instanceof int[]) return ints((int[])o);
        if (o instanceof long[]) { JSONArray a=new JSONArray(); for (long x:(long[])o) a.put(x); return a; }
        if (o instanceof float[]) { JSONArray a=new JSONArray(); for (float x:(float[])o) a.put(Float.valueOf(x)); return a; }
        return o.toString();
    }
    static JSONArray ints(int[] data) {
        JSONArray a=new JSONArray();
        if (data != null) for (int x:data) a.put(x);
        return a;
    }
    static JSONArray sizes(Size[] data) {
        JSONArray a=new JSONArray();
        if (data != null) for (Size x:data) a.put(x.getWidth()+"x"+x.getHeight());
        return a;
    }
    static JSONArray fps(Range<Integer>[] data) {
        JSONArray a=new JSONArray();
        if (data != null) for (Range<Integer> x:data) a.put(x.getLower()+"-"+x.getUpper());
        return a;
    }
    static JSONArray keyNames(Iterable<?> keys) {
        JSONArray a=new JSONArray();
        if (keys != null) for (Object k:keys) a.put(k.toString());
        return a;
    }
    static JSONObject inventory(Context context) throws Exception {
        JSONObject root=new JSONObject();
        root.put("format","Vision Lab camera diagnostic");
        root.put("diagnosticSchema",2);
        root.put("appVersion",context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName);
        root.put("disclaimer","Android-reported capabilities are not proof of working features; confirm on device.");
        JSONObject device=new JSONObject();
        device.put("manufacturer",Build.MANUFACTURER);
        device.put("model",Build.MODEL);
        device.put("device",Build.DEVICE);
        device.put("product",Build.PRODUCT);
        device.put("board",Build.BOARD);
        device.put("hardware",Build.HARDWARE);
        device.put("sdk",Build.VERSION.SDK_INT);
        device.put("release",Build.VERSION.RELEASE);
        device.put("incremental",Build.VERSION.INCREMENTAL);
        root.put("device",device);
        CameraManager cm=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
        JSONArray cameras=new JSONArray();
        for (String id:cm.getCameraIdList()) {
            try { cameras.put(camera(cm,id)); }
            catch (Throwable e) {
                JSONObject err=new JSONObject();
                err.put("cameraId",id);
                err.put("error",e.getClass().getSimpleName()+": "+e.getMessage());
                cameras.put(err);
            }
        }
        root.put("cameras",cameras);
        root.put("codecs",codecs());
        JSONObject gpu=new JSONObject();
        ActivityManager am=(ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am!=null) {
            android.content.pm.ConfigurationInfo info=am.getDeviceConfigurationInfo();
            if(info!=null) gpu.put("openGlEsVersion",info.getGlEsVersion());
        }
        JSONArray features=new JSONArray();
        FeatureInfo[] fs=context.getPackageManager().getSystemAvailableFeatures();
        if(fs!=null) for(FeatureInfo f:fs) {
            if(f.name!=null && (f.name.contains("vulkan") || f.name.contains("camera"))) features.put(f.name);
        }
        gpu.put("relatedFeatures",features);
        gpu.put("gl",glProbe());
        gpu.put("vulkan",vulkan(fs));
        gpu.put("opencl",openCl());
        root.put("graphics",gpu);
        JSONObject motion=new JSONObject();
        SensorManager sm=(SensorManager)context.getSystemService(Context.SENSOR_SERVICE);
        motion.put("gyroscopeAvailable",sm!=null && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)!=null);
        motion.put("accelerometerAvailable",sm!=null && sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)!=null);
        motion.put("rotationVectorAvailable",sm!=null && sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!=null);
        root.put("motionSensors",motion);
        PowerManager pm=(PowerManager)context.getSystemService(Context.POWER_SERVICE);
        if(pm!=null && Build.VERSION.SDK_INT>=29) root.put("thermalStatusAtExport",pm.getCurrentThermalStatus());
        return root;
    }
    static JSONObject camera(CameraManager manager,String id) throws Exception {
        CameraCharacteristics c=manager.getCameraCharacteristics(id);
        JSONObject j=new JSONObject();
        j.put("id",id);
        j.put("lensFacing",readable(c.get(CameraCharacteristics.LENS_FACING)));
        j.put("hardwareLevel",readable(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)));
        j.put("orientation",readable(c.get(CameraCharacteristics.SENSOR_ORIENTATION)));
        j.put("pixelArray",readable(c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)));
        j.put("activeArray",readable(c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)));
        j.put("physicalSizeMm",readable(c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)));
        j.put("sensitivityRangeISO",readable(c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)));
        j.put("exposureTimeRangeNs",readable(c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)));
        j.put("maxFrameDurationNs",readable(c.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION)));
        j.put("lensApertures",readable(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)));
        j.put("focalLengths",readable(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)));
        j.put("capabilities",ints(c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)));
        int[] aeModes=c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES);
        j.put("aeModes",ints(aeModes));
        boolean llb=false;
        if(aeModes!=null) for(int x:aeModes) {
            if(x==android.hardware.camera2.CameraMetadata.CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY) llb=true;
        }
        j.put("lowLightBoostAdvertised",llb);
        j.put("availableAeFpsRanges",fps(c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)));
        j.put("afModes",ints(c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)));
        j.put("stabilizationModes",ints(c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)));
        j.put("noiseReductionModes",ints(c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)));
        j.put("opticalStabilizationModes",ints(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)));
        j.put("rawRequestKeys",keyNames(c.getAvailableCaptureRequestKeys()));
        j.put("rawResultKeys",keyNames(c.getAvailableCaptureResultKeys()));
        StreamConfigurationMap map=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        j.put("step1",step1(c,map));
        if(map!=null) {
            JSONObject output=new JSONObject();
            output.put("video",sizes(map.getOutputSizes(MediaRecorder.class)));
            output.put("jpeg",sizes(map.getOutputSizes(ImageFormat.JPEG)));
            output.put("yuv420",sizes(map.getOutputSizes(ImageFormat.YUV_420_888)));
            output.put("private",sizes(map.getOutputSizes(ImageFormat.PRIVATE)));
            j.put("outputSizes",output);
        }
        try {
            CameraExtensionCharacteristics ext=manager.getCameraExtensionCharacteristics(id);
            j.put("cameraExtensions",ints(ext.getSupportedExtensions().stream().mapToInt(Integer::intValue).toArray()));
            j.put("nightExtensionAdvertised",ext.getSupportedExtensions().contains(CameraExtensionCharacteristics.EXTENSION_NIGHT));
        } catch(Throwable e) {
            j.put("extensionsError",e.getClass().getSimpleName()+": "+e.getMessage());
        }
        return j;
    }
    /** Stores one field; a failure in one field never hides the others. */
    private static void put(JSONObject o,String key,Callable<Object> value) {
        try { o.put(key,value.call()); }
        catch(Throwable e) {
            try { o.put(key,"error: "+e.getClass().getSimpleName()+": "+e.getMessage()); }
            catch(Exception ignored) { }
        }
    }
    static String formatName(int f) {
        switch(f) {
            case ImageFormat.PRIVATE: return "PRIVATE";
            case ImageFormat.YUV_420_888: return "YUV_420_888";
            case ImageFormat.JPEG: return "JPEG";
            case ImageFormat.RAW_SENSOR: return "RAW_SENSOR";
            case ImageFormat.RAW10: return "RAW10";
            case ImageFormat.RAW12: return "RAW12";
            case ImageFormat.RAW_PRIVATE: return "RAW_PRIVATE";
            case ImageFormat.Y8: return "Y8";
            default: return "0x"+Integer.toHexString(f);
        }
    }
    private static Size largest(Iterable<Size> sizes) {
        Size best=null;
        if(sizes!=null) for(Size s:sizes)
            if(best==null||(long)s.getWidth()*s.getHeight()>(long)best.getWidth()*best.getHeight()) best=s;
        return best;
    }
    /** RAW sizes with minimum frame and stall durations, per format. */
    private static JSONObject rawOutputs(StreamConfigurationMap map) throws Exception {
        JSONObject out=new JSONObject();
        int[] formats={ImageFormat.RAW_SENSOR,ImageFormat.RAW10,ImageFormat.RAW12,ImageFormat.RAW_PRIVATE};
        for(int f:formats) {
            JSONArray rows=new JSONArray();
            Size[] normal=map.isOutputSupportedFor(f)?map.getOutputSizes(f):null;
            Size[] high=map.getHighResolutionOutputSizes(f);
            for(Size[] group:new Size[][]{normal,high}) {
                if(group==null) continue;
                boolean highRes=group==high&&group!=normal;
                for(Size s:group) {
                    JSONObject r=new JSONObject();
                    r.put("size",s.getWidth()+"x"+s.getHeight());
                    r.put("highResolutionOnly",highRes);
                    r.put("minFrameDurationNs",map.getOutputMinFrameDuration(f,s));
                    r.put("stallDurationNs",map.getOutputStallDuration(f,s));
                    rows.put(r);
                }
            }
            out.put(formatName(f),rows);
        }
        return out;
    }
    private static JSONArray mandatoryCombinations(CameraCharacteristics c) throws Exception {
        JSONArray a=new JSONArray();
        MandatoryStreamCombination[] combos=c.get(CameraCharacteristics.SCALER_MANDATORY_STREAM_COMBINATIONS);
        if(combos==null) return a;
        for(MandatoryStreamCombination m:combos) {
            JSONObject row=new JSONObject();
            row.put("description",m.getDescription());
            row.put("reprocessable",m.isReprocessable());
            JSONArray streams=new JSONArray();
            for(MandatoryStreamCombination.MandatoryStreamInformation info:m.getStreamsInformation()) {
                JSONObject s=new JSONObject();
                s.put("format",formatName(info.getFormat()));
                s.put("input",info.isInput());
                List<Size> sizes=info.getAvailableSizes();
                Size max=largest(sizes);
                s.put("maxSize",max==null?JSONObject.NULL:max.getWidth()+"x"+max.getHeight());
                s.put("sizeCount",sizes==null?0:sizes.size());
                streams.put(s);
            }
            row.put("streams",streams);
            a.put(row);
        }
        return a;
    }
    /**
     * Step 1 of the research plan: fields still missing to choose exposure,
     * torch, RAW and ISP settings for the processing pipeline.
     */
    static JSONObject step1(CameraCharacteristics c,StreamConfigurationMap map) {
        JSONObject j=new JSONObject();
        put(j,"maxAnalogSensitivityISO",()->readable(c.get(CameraCharacteristics.SENSOR_MAX_ANALOG_SENSITIVITY)));
        put(j,"flashAvailable",()->readable(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)));
        put(j,"flashInfoStrengthMaxLevel",()->readable(c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)));
        put(j,"flashInfoStrengthDefaultLevel",()->readable(c.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL)));
        put(j,"torchStrengthMaxLevel",()->readable(c.get(CameraCharacteristics.FLASH_TORCH_STRENGTH_MAX_LEVEL)));
        put(j,"torchStrengthDefaultLevel",()->readable(c.get(CameraCharacteristics.FLASH_TORCH_STRENGTH_DEFAULT_LEVEL)));
        put(j,"singleFlashStrengthMaxLevel",()->readable(c.get(CameraCharacteristics.FLASH_SINGLE_STRENGTH_MAX_LEVEL)));
        put(j,"singleFlashStrengthDefaultLevel",()->readable(c.get(CameraCharacteristics.FLASH_SINGLE_STRENGTH_DEFAULT_LEVEL)));
        put(j,"tonemapMaxCurvePoints",()->readable(c.get(CameraCharacteristics.TONEMAP_MAX_CURVE_POINTS)));
        put(j,"tonemapModes",()->ints(c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES)));
        put(j,"edgeModes",()->ints(c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)));
        put(j,"hotPixelModes",()->ints(c.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES)));
        put(j,"timestampSource",()->CapabilityText.timestampSource(c.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)));
        put(j,"sessionKeys",()->keyNames(c.getAvailableSessionKeys()));
        put(j,"halInfoVersion",()->readable(c.get(CameraCharacteristics.INFO_VERSION)));
        put(j,"rawWhiteLevel",()->readable(c.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL)));
        put(j,"rawBlackLevelPattern",()->readable(c.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)));
        put(j,"rawColorFilterArrangement",()->readable(c.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)));
        put(j,"rawOutputs",()->map==null?JSONObject.NULL:rawOutputs(map));
        put(j,"mandatoryStreamCombinations",()->mandatoryCombinations(c));
        return j;
    }
    /** Offscreen 1x1 EGL/GLES 3 context to read the GPU strings and extensions. */
    static JSONObject glProbe() {
        JSONObject j=new JSONObject();
        EGLDisplay d=EGL14.EGL_NO_DISPLAY;
        EGLContext ctx=EGL14.EGL_NO_CONTEXT;
        EGLSurface surface=EGL14.EGL_NO_SURFACE;
        try {
            d=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version=new int[2];
            if(d==EGL14.EGL_NO_DISPLAY||!EGL14.eglInitialize(d,version,0,version,1))
                throw new IllegalStateException("eglInitialize falhou");
            j.put("eglVersion",version[0]+"."+version[1]);
            List<String> egl=CapabilityText.splitExtensions(EGL14.eglQueryString(d,EGL14.EGL_EXTENSIONS));
            int[] attrs={EGL14.EGL_RENDERABLE_TYPE,EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_NONE};
            EGLConfig[] configs=new EGLConfig[1];
            int[] count=new int[1];
            if(!EGL14.eglChooseConfig(d,attrs,0,configs,0,1,count,0)||count[0]<1)
                throw new IllegalStateException("Sem EGLConfig GLES 3");
            ctx=EGL14.eglCreateContext(d,configs[0],EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
            if(ctx==null||ctx==EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("Sem contexto GLES 3");
            surface=EGL14.eglCreatePbufferSurface(d,configs[0],
                    new int[]{EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE},0);
            if(surface==null||surface==EGL14.EGL_NO_SURFACE) throw new IllegalStateException("Sem pbuffer");
            if(!EGL14.eglMakeCurrent(d,surface,surface,ctx)) throw new IllegalStateException("eglMakeCurrent falhou");
            j.put("vendor",GLES30.glGetString(GLES30.GL_VENDOR));
            j.put("renderer",GLES30.glGetString(GLES30.GL_RENDERER));
            j.put("version",GLES30.glGetString(GLES30.GL_VERSION));
            j.put("shadingLanguage",GLES30.glGetString(GLES30.GL_SHADING_LANGUAGE_VERSION));
            int[] max=new int[1];
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE,max,0);
            j.put("maxTextureSize",max[0]);
            List<String> gl=CapabilityText.splitExtensions(GLES30.glGetString(GLES30.GL_EXTENSIONS));
            JSONObject plan=new JSONObject();
            for(String name:CapabilityText.PLAN_GL_EXTENSIONS) plan.put(name,CapabilityText.hasExtension(gl,name));
            for(String name:CapabilityText.PLAN_EGL_EXTENSIONS) plan.put(name,CapabilityText.hasExtension(egl,name));
            j.put("planExtensions",plan);
            j.put("glExtensions",new JSONArray(gl));
            j.put("eglExtensions",new JSONArray(egl));
        } catch(Throwable e) {
            try { j.put("error",e.getClass().getSimpleName()+": "+e.getMessage()); } catch(Exception ignored) { }
        } finally {
            if(d!=EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(d,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
                if(surface!=null&&surface!=EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(d,surface);
                if(ctx!=null&&ctx!=EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(d,ctx);
                EGL14.eglReleaseThread();
                EGL14.eglTerminate(d);
            }
        }
        return j;
    }
    /** Vulkan version/level as declared by the system feature list. */
    static JSONObject vulkan(FeatureInfo[] features) throws Exception {
        JSONObject j=new JSONObject();
        j.put("hardwareVersion","not_declared");
        if(features!=null) for(FeatureInfo f:features) {
            if(f.name==null) continue;
            switch(f.name) {
                case "android.hardware.vulkan.version": j.put("hardwareVersion",CapabilityText.vulkanVersion(f.version)); break;
                case "android.hardware.vulkan.level": j.put("hardwareLevel",f.version); break;
                case "android.hardware.vulkan.compute": j.put("hardwareCompute",f.version); break;
                case "android.software.vulkan.deqp.level": j.put("deqpLevel",CapabilityText.deqpLevel(f.version)); break;
                case "android.software.opengles.deqp.level": j.put("openGlEsDeqpLevel",CapabilityText.deqpLevel(f.version)); break;
                default: break;
            }
        }
        return j;
    }
    /**
     * OpenCL presence only: the version needs a native clGetPlatformInfo call
     * (NDK), which this app does not have.
     */
    static JSONObject openCl() {
        JSONObject j=new JSONObject();
        put(j,"versionNote",()->"Versão OpenCL não medida: exige consulta nativa (NDK).");
        for(String path:new String[]{"/vendor/etc/public.libraries.txt","/system/etc/public.libraries.txt"}) {
            put(j,path,()->{
                String body=new String(Files.readAllBytes(Paths.get(path)),StandardCharsets.UTF_8);
                List<String> libs=CapabilityText.publicLibraries(body);
                JSONObject r=new JSONObject();
                r.put("libraryCount",libs.size());
                r.put("openClLibraries",new JSONArray(CapabilityText.openClLibraries(libs)));
                return r;
            });
        }
        return j;
    }
    static JSONArray codecs() {
        JSONArray a=new JSONArray();
        try {
            for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
                if(!info.isEncoder()) continue;
                for(String mime:info.getSupportedTypes()) {
                    if(!mime.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_AVC)
                            && !mime.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_HEVC)) continue;
                    JSONObject row=new JSONObject();
                    row.put("name",info.getName());
                    row.put("mime",mime);
                    if(Build.VERSION.SDK_INT>=29) row.put("hardwareAccelerated",info.isHardwareAccelerated());
                    try {
                        MediaCodecInfo.VideoCapabilities cap=info.getCapabilitiesForType(mime).getVideoCapabilities();
                        if(cap!=null) {
                            row.put("720p15",cap.areSizeAndRateSupported(1280,720,15));
                            row.put("720p30",cap.areSizeAndRateSupported(1280,720,30));
                            row.put("1080p15",cap.areSizeAndRateSupported(1920,1080,15));
                            row.put("1080p30",cap.areSizeAndRateSupported(1920,1080,30));
                            row.put("supportedWidths",cap.getSupportedWidths().toString());
                            row.put("supportedHeights",cap.getSupportedHeights().toString());
                        }
                    } catch(Throwable e) { row.put("detailError",String.valueOf(e)); }
                    a.put(row);
                }
            }
        } catch(Throwable e) { a.put("codecInventoryError="+e); }
        return a;
    }
}
