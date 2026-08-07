#include <jni.h>
#include <string>
#include <vector>
#include <cmath>
#include <algorithm>
#include <android/log.h>

#define LOG_TAG "VisionEngineNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * High-performance C++ Vision & Homography Engine for RC Car Tracking.
 * Includes Direct Linear Transform (DLT) 4-point Homography computation,
 * Perspective Warping, and real-time HSV color/blob detection tracking.
 */

// Direct Linear Transform (DLT) for 4-point Homography Matrix
extern "C" JNIEXPORT jboolean JNICALL
Java_com_visionrc_autonav_vision_VisionEngineJNI_computeHomographyMatrixNative(
        JNIEnv *env,
        jobject thiz,
        jfloatArray srcPoints, // 8 floats: x0,y0, x1,y1, x2,y2, x3,y3
        jfloatArray dstPoints, // 8 floats: u0,v0, u1,v1, u2,v2, u3,v3
        jfloatArray outHMatrix // 9 floats output 3x3 matrix
) {
    jfloat src[8];
    jfloat dst[8];
    env->GetFloatArrayRegion(srcPoints, 0, 8, src);
    env->GetFloatArrayRegion(dstPoints, 0, 8, dst);

    // Build 8x8 linear matrix A for system A * h = b
    // where h = [h00, h01, h02, h10, h11, h12, h20, h21]^T and h22 = 1.0
    double A[8][8];
    double B[8];

    for (int i = 0; i < 4; ++i) {
        double x = src[i * 2];
        double y = src[i * 2 + 1];
        double u = dst[i * 2];
        double v = dst[i * 2 + 1];

        // Row 2*i: x, y, 1, 0, 0, 0, -u*x, -u*y = u
        A[2 * i][0] = x;     A[2 * i][1] = y;     A[2 * i][2] = 1.0;
        A[2 * i][3] = 0.0;   A[2 * i][4] = 0.0;   A[2 * i][5] = 0.0;
        A[2 * i][6] = -u * x; A[2 * i][7] = -u * y;
        B[2 * i] = u;

        // Row 2*i + 1: 0, 0, 0, x, y, 1, -v*x, -v*y = v
        A[2 * i + 1][0] = 0.0;   A[2 * i + 1][1] = 0.0;   A[2 * i + 1][2] = 0.0;
        A[2 * i + 1][3] = x;     A[2 * i + 1][4] = y;     A[2 * i + 1][5] = 1.0;
        A[2 * i + 1][6] = -v * x; A[2 * i + 1][7] = -v * y;
        B[2 * i + 1] = v;
    }

    // Solve system A * h = B using Gaussian elimination with pivoting
    for (int i = 0; i < 8; i++) {
        // Pivot selection
        int maxRow = i;
        for (int k = i + 1; k < 8; k++) {
            if (std::abs(A[k][i]) > std::abs(A[maxRow][i])) {
                maxRow = k;
            }
        }
        for (int k = i; k < 8; k++) {
            std::swap(A[i][k], A[maxRow][k]);
        }
        std::swap(B[i], B[maxRow]);

        if (std::abs(A[i][i]) < 1e-12) {
            LOGE("Homography matrix singular or degenerate configuration.");
            return JNI_FALSE;
        }

        for (int k = i + 1; k < 8; k++) {
            double c = -A[k][i] / A[i][i];
            for (int j = i; j < 8; j++) {
                if (i == j) {
                    A[k][j] = 0;
                } else {
                    A[k][j] += c * A[i][j];
                }
            }
            B[k] += c * B[i];
        }
    }

    // Back substitution
    double h[9];
    for (int i = 7; i >= 0; i--) {
        h[i] = B[i];
        for (int j = i + 1; j < 8; j++) {
            h[i] -= A[i][j] * h[j];
        }
        h[i] /= A[i][i];
    }
    h[8] = 1.0; // Normalized h22

    jfloat H_float[9];
    for (int i = 0; i < 9; i++) {
        H_float[i] = static_cast<jfloat>(h[i]);
    }

    env->SetFloatArrayRegion(outHMatrix, 0, 9, H_float);
    return JNI_TRUE;
}

// Map point (x, y) through 3x3 Homography H matrix
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_visionrc_autonav_vision_VisionEngineJNI_transformPointNative(
        JNIEnv *env,
        jobject thiz,
        jfloatArray hMatrix, // 9 floats
        jfloat x,
        jfloat y
) {
    jfloat h[9];
    env->GetFloatArrayRegion(hMatrix, 0, 9, h);

    float denom = h[6] * x + h[7] * y + h[8];
    if (std::abs(denom) < 1e-7f) {
        denom = 1e-7f;
    }

    float u = (h[0] * x + h[1] * y + h[2]) / denom;
    float v = (h[3] * x + h[4] * y + h[5]) / denom;

    jfloatArray result = env->NewFloatArray(2);
    jfloat res[2] = {u, v};
    env->SetFloatArrayRegion(result, 0, 2, res);
    return result;
}

// Low-latency YUV/RGBA Color Blob Detection & Centroid Tracker
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_visionrc_autonav_vision_VisionEngineJNI_trackCarBlobNative(
        JNIEnv *env,
        jobject thiz,
        jbyteArray nv21Data,
        jint width,
        jint height,
        jint minH, jint maxH,
        jint minS, jint maxS,
        jint minV, jint maxV
) {
    jbyte *yuv = env->GetByteArrayElements(nv21Data, NULL);
    if (!yuv) {
        return NULL;
    }

    // Convert YUV (NV21) to RGB/HSV sampling for centroid tracking
    long sumX = 0;
    long sumY = 0;
    int matchCount = 0;

    int frameSize = width * height;

    // Sub-sample grid step for performance optimization (every 2 pixels)
    int step = 2;

    for (int y = 0; y < height; y += step) {
        int uvIndex = frameSize + (y >> 1) * width;
        for (int x = 0; x < width; x += step) {
            int yIndex = y * width + x;

            int Y = yuv[yIndex] & 0xFF;
            int V = yuv[uvIndex + (x & ~1)] & 0xFF;
            int U = yuv[uvIndex + (x & ~1) + 1] & 0xFF;

            // Fast YUV to RGB Conversion
            int r = Y + (1370705 * (V - 128) >> 16);
            int g = Y - (337633 * (U - 128) + 698008 * (V - 128) >> 16);
            int b = Y + (1732480 * (U - 128) >> 16);

            r = std::clamp(r, 0, 255);
            g = std::clamp(g, 0, 255);
            b = std::clamp(b, 0, 255);

            // RGB to HSV Conversion
            int cmax = std::max({r, g, b});
            int cmin = std::min({r, g, b});
            int diff = cmax - cmin;

            int hVal = 0;
            int sVal = (cmax == 0) ? 0 : (255 * diff / cmax);
            int vVal = cmax;

            if (diff != 0) {
                if (cmax == r) {
                    hVal = (60 * (g - b) / diff + 360) % 360;
                } else if (cmax == g) {
                    hVal = (60 * (b - r) / diff + 120);
                } else {
                    hVal = (60 * (r - g) / diff + 240);
                }
            }

            // OpenCV HSV H range is 0-180
            int hOpenCV = hVal / 2;

            if (hOpenCV >= minH && hOpenCV <= maxH &&
                sVal >= minS && sVal <= maxS &&
                vVal >= minV && vVal <= maxV) {
                sumX += x;
                sumY += y;
                matchCount++;
            }
        }
    }

    env->ReleaseByteArrayElements(nv21Data, yuv, JNI_ABORT);

    float cx = -1.0f;
    float cy = -1.0f;
    float area = 0.0f;
    float confidence = 0.0f;

    if (matchCount > 15) { // Minimum blob threshold
        cx = static_cast<float>(sumX) / matchCount;
        cy = static_cast<float>(sumY) / matchCount;
        area = static_cast<float>(matchCount * step * step);
        confidence = std::min(1.0f, area / 2500.0f);
    }

    jfloatArray result = env->NewFloatArray(4);
    jfloat res[4] = {cx, cy, area, confidence};
    env->SetFloatArrayRegion(result, 0, 4, res);
    return result;
}
