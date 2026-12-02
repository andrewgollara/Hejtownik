package pl.hejtownik.android.login

import java.net.URI

object WebLoginScripts {

    const val ALLOWED_HOST = "www.hejto.pl"

    fun isAllowedNavigation(url: String?): Boolean {
        val uri = try {
            URI(url ?: return false)
        } catch (e: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) && uri.host.equals(ALLOWED_HOST, ignoreCase = true) && uri.userInfo == null && (uri.port == -1 || uri.port == 443)
    }

    fun acceptedCookies(header: String?, accept: (String) -> Boolean): Map<String, String> {
        if (header.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (part in header.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim()
            if (accept(name)) out[name] = part.substring(eq + 1).trim()
        }
        return out
    }

    fun jsString(text: String): String {
        val sb = StringBuilder(text.length + 2).append('"')
        for (c in text) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == ' ' -> sb.append("\\u2028")
                c == ' ' -> sb.append("\\u2029")
                c == '<' -> sb.append("\\u003c")
                c == '>' -> sb.append("\\u003e")
                c == '&' -> sb.append("\\u0026")
                c.code < 0x20 -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    const val PROBE = """(function(){
var u=document.querySelector('input[name="username"]'),p=document.querySelector('input[name="password"]');
if(document.body&&document.body.innerText.indexOf('Niepoprawna nazwa użytkownika lub hasło')>=0)return 'rejected';
if(u&&p)return 'form';
var t=(document.title||'').toLowerCase();
if(t.indexOf('just a moment')>=0||t.indexOf('attention required')>=0||document.querySelector('#challenge-form,#cf-challenge-running,.cf-turnstile,#challenge-error-text'))return 'challenge';
return 'none';})()"""

    fun fillAndSubmit(username: String, password: String): String =
        """(function(){
var u=document.querySelector('input[name="username"]'),p=document.querySelector('input[name="password"]');
if(!u||!p)return 'noform';
var set=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;
set.call(u,${jsString(username)});u.dispatchEvent(new Event('input',{bubbles:true}));
set.call(p,${jsString(password)});p.dispatchEvent(new Event('input',{bubbles:true}));
var f=u.form||p.form;
if(!f)return 'noform';
if(f.requestSubmit)f.requestSubmit();else{var b=f.querySelector('button[type="submit"],button');if(!b)return 'noform';b.click();}
return 'submitted';})()"""
}
