package com.example.awake.data.remote

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONTokener
import java.net.URI

/** 按学校保存成功登录的脱敏学号，不保存账号原文或密码。 */
class LoginStudentIdStore(context: Context) {
    private val preferences = context.getSharedPreferences("login_student_ids", Context.MODE_PRIVATE)

    fun get(schoolCode: String): String? = preferences.getString(schoolCode, null)

    fun save(schoolCode: String, maskedStudentId: String) {
        preferences.edit().putString(schoolCode, maskedStudentId).apply()
    }

    fun clear(schoolCode: String) {
        preferences.edit().remove(schoolCode).apply()
    }
}

/** 在官方登录页监听账号字段；仅在认证成功后提交脱敏学号。 */
class LoginStudentIdCapture(
    private val store: LoginStudentIdStore,
    private val schoolCode: String,
    private val allowedHost: (String) -> Boolean
) {
    @Volatile private var pendingId: String? = null
    private var generation = 0
    val authenticatedStudentIdMasked: String? get() = store.get(schoolCode)

    private val bridge = object {
        @JavascriptInterface
        fun record(maskedId: String) {
            if (MASKED_ID.matches(maskedId)) pendingId = maskedId
        }
    }

    fun attach(view: WebView) {
        generation += 1
        pendingId = null
        view.addJavascriptInterface(bridge, BRIDGE_NAME)
    }

    fun onPageFinished(view: WebView, url: String?) {
        if (isAllowed(url)) view.evaluateJavascript(CAPTURE_SCRIPT, null)
    }

    fun complete(view: WebView, onComplete: () -> Unit) {
        val attempt = generation
        if (!isAllowed(view.url)) {
            onComplete()
            return
        }
        view.evaluateJavascript(CAPTURE_SCRIPT) { raw ->
            if (generation != attempt) return@evaluateJavascript
            val pageId = runCatching { JSONTokener(raw.orEmpty()).nextValue() as? String }.getOrNull()
            pageId?.takeIf { MASKED_ID.matches(it) }?.let { pendingId = it }
            // 新认证无法识别账号时清除旧值，避免切换账号后继续绑定上一个学号。
            pendingId?.let { store.save(schoolCode, it) } ?: store.clear(schoolCode)
            onComplete()
        }
    }

    fun cancel(view: WebView) {
        generation += 1
        pendingId = null
        view.removeJavascriptInterface(BRIDGE_NAME)
    }

    fun clear() {
        generation += 1
        pendingId = null
        store.clear(schoolCode)
    }

    private fun isAllowed(url: String?): Boolean = runCatching {
        val uri = URI(url.orEmpty())
        uri.scheme in setOf("https", "http") && allowedHost(uri.host.orEmpty().lowercase())
    }.getOrDefault(false)

    companion object {
        private const val BRIDGE_NAME = "AwakeLoginStudentId"
        private val MASKED_ID = Regex("(?:[A-Za-z0-9]{2}\\*{4}[A-Za-z0-9]{2}|\\*{4})")

        internal val CAPTURE_SCRIPT = """
            (() => {
              const mask = value => {
                value = String(value || '').trim();
                if (!/^[A-Za-z0-9]{4,32}${'$'}/.test(value)) return null;
                return value.length <= 4 ? '****' : value.slice(0, 2) + '****' + value.slice(-2);
              };
              const read = () => {
                const fields = document.querySelectorAll(
                  'input#username,input#un,input#account,input#userId,input#xh,' +
                  'input[name="username"],input[name="userName"],input[name="account"],' +
                  'input[name="userId"],input[name="j_username"],input[name="xh"],input[autocomplete="username"]'
                );
                for (const field of fields) {
                  if (['password', 'email'].includes(field.type)) continue;
                  const id = mask(field.value);
                  if (id) return id;
                }
                // 扫码或已有会话登录时，从已认证页面的用户信息读取。
                const user = window.USER || window.WIS_EMAP_CONFIG?.userInfo || window._userInfo;
                return mask(user?.userId || user?.userName || user?.xh || user?.XH);
              };
              const report = () => {
                const id = read();
                if (id) window.AwakeLoginStudentId.record(id);
                return id;
              };
              if (!window.__awakeStudentIdInstalled) {
                window.__awakeStudentIdInstalled = true;
                ['input', 'change', 'submit', 'click'].forEach(event =>
                  document.addEventListener(event, report, true));
              }
              return report();
            })();
        """.trimIndent()
    }
}
