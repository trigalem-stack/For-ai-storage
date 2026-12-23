/*
 * JNI-мост к нативной Maia (Rust). Сам Rust-JNI不使用: писать JNI вручную на
 * Rust без крейта jni неудобно, поэтому здесь тонкая прослойка на C, а вся
 * математика — в libmaia_core.a (статическая библиотека из rust/).
 *
 * Плоскости идут строкой из '0'/'1' (в Maia все плоскости бинарные): так их
 * можно передать из WebView без тяжёлых буферов.
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>

extern int maia_load(const unsigned char *ptr, size_t len);
extern int maia_planes(void);
extern int maia_forward(const float *planes, float *policy_out, float *wdl_out);
extern int maia_forward_batch(const float *planes, size_t count, size_t threads,
                              float *policy_out, float *wdl_out);

JNIEXPORT jint JNICALL
Java_com_trigalem_maia1900chess_MainActivity_maiaLoad(JNIEnv *env, jclass cls, jbyteArray arr)
{
  if (!arr) return 0;
  jsize n = (*env)->GetArrayLength(env, arr);
  jbyte *buf = (*env)->GetByteArrayElements(env, arr, NULL);
  if (!buf) return 0;
  int ok = maia_load((const unsigned char *)buf, (size_t)n);
  (*env)->ReleaseByteArrayElements(env, arr, buf, JNI_ABORT);
  return ok;
}

JNIEXPORT jint JNICALL
Java_com_trigalem_maia1900chess_MainActivity_maiaReady(JNIEnv *env, jclass cls)
{
  return maia_planes();
}

/*
 * Возвращает строку "w;d;l|idx:logit,idx:logit,..." — только верх политики
 * (её хватает для выбора среди легальных ходов), чтобы не гонять 5120 чисел.
 */
JNIEXPORT jstring JNICALL
Java_com_trigalem_maia1900chess_MainActivity_maiaEval(JNIEnv *env, jclass cls, jstring planesStr, jint topK)
{
  if (!planesStr) return NULL;
  const char *s = (*env)->GetStringUTFChars(env, planesStr, NULL);
  if (!s) return NULL;
  int planes = maia_planes();
  if (planes <= 0) { (*env)->ReleaseStringUTFChars(env, planesStr, s); return NULL; }

  size_t need = (size_t)planes * 64;
  float *planesF = (float *)malloc(need * sizeof(float));
  float *policy = (float *)malloc(5120 * sizeof(float));
  float wdl[3] = {0, 0, 0};
  if (!planesF || !policy) { free(planesF); free(policy); (*env)->ReleaseStringUTFChars(env, planesStr, s); return NULL; }

  size_t i = 0, k = 0;
  for (; s[i] && k < need; i++) {
    char c = s[i];
    if (c == '0' || c == '1') planesF[k++] = (c == '1') ? 1.0f : 0.0f;
  }
  (*env)->ReleaseStringUTFChars(env, planesStr, s);
  if (k < need) { free(planesF); free(policy); return NULL; }

  if (!maia_forward(planesF, policy, wdl)) { free(planesF); free(policy); return NULL; }

  int K = topK > 0 ? topK : 64;
  if (K > 5120) K = 5120;
  char *out = (char *)malloc(32 * 1024);
  if (!out) { free(planesF); free(policy); return NULL; }
  int off = snprintf(out, 32 * 1024, "%.5f;%.5f;%.5f|", wdl[0], wdl[1], wdl[2]);
  /* простой выбор верхних K индексов политики */
  unsigned char *used = (unsigned char *)calloc(5120, 1);
  for (int t = 0; t < K; t++) {
    int bi = -1; float bv = -1e30f;
    for (int j = 0; j < 5120; j++) {
      if (used[j]) continue;
      if (policy[j] > bv) { bv = policy[j]; bi = j; }
    }
    if (bi < 0) break;
    used[bi] = 1;
    off += snprintf(out + off, 32 * 1024 - off, "%d:%.5f,", bi, bv);
    if (off > 32 * 1024 - 64) break;
  }
  free(used); free(planesF); free(policy);
  jstring res = (*env)->NewStringUTF(env, out);
  free(out);
  return res;
}

/*
 * Пакетная оценка: строки плоскостей разделены '\n' (по одной на позицию).
 * Внутри Rust считает их в 4 потока. Возвращает результат по строке на позицию:
 * "w;d;l|idx:logit,..." — как и одиночный eval.
 */
JNIEXPORT jobjectArray JNICALL
Java_com_trigalem_maia1900chess_MainActivity_maiaEvalBatch(JNIEnv *env, jclass cls, jstring joined, jint topK)
{
  if (!joined) return NULL;
  int planes = maia_planes();
  if (planes <= 0) return NULL;
  const char *s = (*env)->GetStringUTFChars(env, joined, NULL);
  if (!s) return NULL;

  /* считаем число строк */
  int count = 1;
  for (const char *q = s; *q; q++) if (*q == '\n') count++;
  size_t per = (size_t)planes * 64;
  float *all = (float *)malloc(per * count * sizeof(float));
  float *pol = (float *)malloc((size_t)5120 * count * sizeof(float));
  float *wdls = (float *)malloc((size_t)3 * count * sizeof(float));
  if (!all || !pol || !wdls) { (*env)->ReleaseStringUTFChars(env, joined, s); return NULL; }

  int idx = 0; size_t k = 0;
  for (const char *q = s; ; q++) {
    char c = *q;
    if (c == '0' || c == '1') {
      if (idx < count) all[(size_t)idx * per + k] = (c == '1') ? 1.0f : 0.0f;
      k++;
      if (k >= per) { k = 0; idx++; }
    }
    if (c == '\n' || c == '\0') {
      if (k != 0) { idx++; k = 0; }   /* строка неполная — считаем как есть */
      if (c == '\0') break;
    }
  }
  (*env)->ReleaseStringUTFChars(env, joined, s);

  if (!maia_forward_batch(all, (size_t)count, 4, pol, wdls)) {
    free(all); free(pol); free(wdls); return NULL;
  }

  jclass strCls = (*env)->FindClass(env, "java/lang/String");
  jobjectArray out = (*env)->NewObjectArray(env, count, strCls, NULL);
  int K = topK > 0 ? topK : 64;
  for (int i = 0; i < count; i++) {
    char *buf = (char *)malloc(32 * 1024);
    if (!buf) continue;
    int off = snprintf(buf, 32 * 1024, "%.5f;%.5f;%.5f|", wdls[i*3], wdls[i*3+1], wdls[i*3+2]);
    const float *p = pol + (size_t)i * 5120;
    unsigned char *used = (unsigned char *)calloc(5120, 1);
    for (int t = 0; t < K; t++) {
      int bi = -1; float bv = -1e30f;
      for (int j = 0; j < 5120; j++) {
        if (used[j]) continue;
        if (p[j] > bv) { bv = p[j]; bi = j; }
      }
      if (bi < 0) break;
      used[bi] = 1;
      off += snprintf(buf + off, 32 * 1024 - off, "%d:%.5f,", bi, bv);
      if (off > 32 * 1024 - 64) break;
    }
    free(used);
    jstring js = (*env)->NewStringUTF(env, buf);
    (*env)->SetObjectArrayElement(env, out, i, js);
    (*env)->DeleteLocalRef(env, js);
    free(buf);
  }
  free(all); free(pol); free(wdls);
  return out;
}
