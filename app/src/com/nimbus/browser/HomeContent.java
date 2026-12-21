package com.nimbus.browser;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Стартовая страница новой вкладки: поиск + сетка плиток (свой дизайн, вайбы Табло
 * без чужого железа). Плитки — монограммы первой буквы с детерминированным оттенком
 * из палитры; хранение — prefs "tiles" (JSON [{n,u}]). Долгое нажатие убирает плитку.
 */
public final class HomeContent {

    private static final String DEFAULT_TILES =
            "[{\"n\":\"Яндекс\",\"u\":\"https://ya.ru\"},"
          + "{\"n\":\"YouTube\",\"u\":\"https://youtube.com\"},"
          + "{\"n\":\"GitHub\",\"u\":\"https://github.com\"},"
          + "{\"n\":\"Wikipedia\",\"u\":\"https://ru.wikipedia.org\"},"
          + "{\"n\":\"Habr\",\"u\":\"https://habr.com\"},"
          + "{\"n\":\"OK.ru\",\"u\":\"https://ok.ru\"},"
          + "{\"n\":\"Rutube\",\"u\":\"https://rutube.ru\"},"
          + "{\"n\":\"Wildberries\",\"u\":\"https://wildberries.ru\"},"
          + "{\"n\":\"Avito\",\"u\":\"https://avito.ru\"},"
          + "{\"n\":\"Telegram Web\",\"u\":\"https://web.telegram.org\"}]";

    /** Ограниченная палитра оттенков (теория цвета: 6 умеренно насыщенных на тёмной базе). */
    private static final String[] TINTS =
            {"#FA3E1E", "#FFC24A", "#22C55E", "#38BDF8", "#A78BFA", "#F472B6"};

    public static JSONArray tiles(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
        String s = p.getString("tiles", null);
        try {
            if (s != null) {
                JSONArray a = new JSONArray(s);
                if (a.length() > 0) return a;
            }
        } catch (Exception ignored) {}
        try {
            return new JSONArray(DEFAULT_TILES);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static void addTile(Context ctx, String name, String url) {
        if (name == null || url == null) return;
        name = name.trim();
        url = url.trim();
        if (name.isEmpty() || url.isEmpty()) return;
        if (!url.contains("://")) url = "https://" + url;
        SharedPreferences p = ctx.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
        JSONArray a;
        try {
            String s = p.getString("tiles", null);
            a = (s != null) ? new JSONArray(s) : tiles(ctx);
        } catch (Exception e) {
            a = tiles(ctx);
        }
        try {
            JSONObject o = new JSONObject();
            o.put("n", name);
            o.put("u", url);
            // дубликаты по url не плодим
            for (int i = 0; i < a.length(); i++) {
                if (url.equals(a.getJSONObject(i).optString("u"))) return;
            }
            a.put(o);
            p.edit().putString("tiles", a.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static void removeTile(Context ctx, String url) {
        SharedPreferences p = ctx.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
        try {
            String s = p.getString("tiles", null);
            JSONArray a = (s != null) ? new JSONArray(s) : tiles(ctx);
            JSONArray keep = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                if (!url.equals(a.getJSONObject(i).optString("u"))) keep.put(a.getJSONObject(i));
            }
            p.edit().putString("tiles", keep.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static String build(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
        String engine = p.getString("engine", SettingsActivity.DEFAULT_ENGINE);
        JSONArray src = tiles(ctx);
        JSONArray js = new JSONArray();
        for (int i = 0; i < src.length(); i++) {
            try {
                JSONObject o = src.getJSONObject(i);
                String u = o.optString("u");
                JSONObject e = new JSONObject();
                e.put("n", o.optString("n"));
                e.put("u", u);
                e.put("c", TINTS[Math.abs(u.hashCode()) % TINTS.length]);
                js.put(e);
            } catch (Exception ignored) {}
        }
        // 3.5.0: цвета домашней страницы берутся из палитры — светлая тема тоже живая
        String s3 = Ui.hex(Ui.light ? 0xFFDDE3EC : 0xFF252C3D);
        String bd = Ui.hex(Ui.light ? 0xFFC9D2E0 : 0xFF2A3040);
        return HTML.replace("__TILES__", js.toString())
                   .replace("__ENGINE__", JSONObject.quote(engine == null ? "" : engine))
                   .replace("__BG__", Ui.hex(Ui.BG))
                   .replace("__TXT__", Ui.hex(Ui.TXT))
                   .replace("__TXT2__", Ui.hex(Ui.TXT2))
                   .replace("__SURF__", Ui.hex(Ui.SURF))
                   .replace("__SURF2__", Ui.hex(Ui.SURF2))
                   .replace("__SURF3__", s3)
                   .replace("__BORDER__", bd);
    }

    private static final String HTML =
        "<!doctype html><html><head><meta charset=\"utf-8\">"
      + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">"
      + "<style>"
      + "html,body{margin:0;min-height:100%;background:__BG__;color:__TXT__;"
      + "font-family:Roboto,system-ui,sans-serif;-webkit-tap-highlight-color:transparent}"
      + ".wrap{max-width:960px;margin:0 auto;padding:44px 20px 24px}"
      + "@keyframes pop{from{opacity:0;transform:translateY(16px) scale(.92)}to{opacity:1;transform:none}}"
      + "@keyframes drop{from{opacity:0;transform:translateY(-10px)}to{opacity:1;transform:none}}"
      + "h1{font-size:22px;font-weight:600;margin:0 0 18px;animation:drop .3s ease-out both}"
      + "h1 span{display:inline-block;white-space:pre}"
      + ".sbox{display:flex;gap:10px;animation:drop .34s .05s ease-out both}"
      + ".qw{flex:1;position:relative;min-width:0;background:__SURF2__;border:1px solid __BORDER__;"
      + "border-radius:26px;height:52px;transition:border-color .18s ease,box-shadow .18s ease,background .18s ease}"
      + ".qw:focus-within{border-color:#FA3E1E;box-shadow:0 0 0 4px rgba(250,62,30,.16);background:__SURF3__}"
      + ".qw input{position:absolute;top:0;left:0;width:100%;height:100%;background:transparent;"
      + "border:0;outline:none;color:transparent;caret-color:#FA3E1E;font-size:17px;"
      + "padding:0 20px;font-family:inherit;margin:0}"
      + ".qo{position:absolute;top:0;left:0;width:100%;height:100%;padding:0 20px;display:flex;"
      + "align-items:center;white-space:pre;overflow:hidden;pointer-events:none;font-size:17px;"
      + "color:__TXT__;font-family:inherit}"
      + "@keyframes chr{from{opacity:0;transform:translateY(9px) scale(.55)}to{opacity:1;transform:none}}"
      + ".qo span{display:inline-block;animation:chr .2s cubic-bezier(.34,1.56,.64,1) both}"
      + ".qo .ph{color:__TXT2__;animation:none}"
      + "button{background:#FA3E1E;border:0;border-radius:26px;height:52px;padding:0 22px;"
      + "color:#fff;font-size:16px;font-weight:600;transition:transform .12s ease,filter .15s ease}"
      + "button:active{transform:scale(.94);filter:brightness(1.12)}"
      + ".grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(112px,1fr));gap:14px;margin-top:30px}"
      + ".tile{background:__SURF__;border-radius:18px;padding:16px 8px;text-align:center;"
      + "animation:pop .38s cubic-bezier(.34,1.56,.64,1) both;transition:transform .12s}"
      + ".tile:active{transform:scale(.93)}"
      + ".mono{width:46px;height:46px;border-radius:14px;margin:0 auto;color:#10131A;"
      + "font-size:20px;font-weight:700;line-height:46px}"
      + ".name{font-size:12px;color:__TXT2__;margin-top:8px;white-space:nowrap;overflow:hidden;"
      + "text-overflow:ellipsis}"
      + ".hint{color:__TXT2__;font-size:12px;margin-top:22px;line-height:1.5;"
      + "animation:drop .4s .1s ease-out both}"
      + "@media (prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}"
      + "</style></head><body><div class=\"wrap\">"
      + "<h1>Новая вкладка</h1>"
      + "<form class=\"sbox\" id=\"f\">"
      + "<div class=\"qw\"><input id=\"q\" autocomplete=\"off\" spellcheck=\"false\">"
      + "<div class=\"qo\" id=\"qo\"></div></div>"
      + "<button type=\"submit\">Найти</button></form>"
      + "<div class=\"grid\" id=\"g\"></div>"
      + "<div class=\"hint\">Долгое нажатие на плитку — убрать её. "
      + "Новые плитки — в меню браузера («Добавить плитку»).</div>"
      + "</div><script>"
      + "var T=__TILES__;var ENG=__ENGINE__;"
      + "var g=document.getElementById('g');"
      // 3.4.1: посимвольная анимация набора в главной строке поиска.
      // Настоящий input остаётся (имеет невидимый текст и видимый каретку),
      // а поверх него рисуется слой из отдельных span-букв: дописанные буквы
      // «выпрыгивают» с пружиной; при удалении/вставке посередине — мгновеный перерисов.
      + "var q=document.getElementById('q'),qo=document.getElementById('qo'),lastV=null;"
      + "function ph(){qo.innerHTML='';var s=document.createElement('span');s.className='ph';"
      + "s.textContent='Поиск или адрес';qo.appendChild(s);qo.scrollLeft=0;}"
      + "function sync(){"
      + "var v=q.value;if(v===lastV)return;var old=lastV;lastV=v;"
      + "if(v===''){ph();return;}"
      + "if(qo.firstChild&&qo.firstChild.className==='ph')qo.innerHTML='';"
      + "if(old===null||old===undefined)old='';"
      + "var p=0;while(p<old.length&&p<v.length&&old[p]===v[p])p++;"
      + "if(qo.children.length===old.length&&p>=old.length){"
      + "for(var k=p;k<v.length;k++){var s=document.createElement('span');s.textContent=v[k];qo.appendChild(s);}"
      + "}else{qo.innerHTML='';for(var k=0;k<v.length;k++){var s=document.createElement('span');s.textContent=v[k];qo.appendChild(s);}}"
      + "qo.scrollLeft=q.scrollLeft;}"
      + "q.addEventListener('input',sync);"
      + "q.addEventListener('scroll',function(){qo.scrollLeft=q.scrollLeft;});"
      + "ph();"
      // 3.6.0: заголовок «Новая вкладка» появляется по буквам
      + "var h=document.querySelector('h1');var ht=h.textContent;h.textContent='';"
      + "for(var i=0;i<ht.length;i++){var s=document.createElement('span');s.textContent=ht[i];"
      + "s.style.animation='chr .3s cubic-bezier(.34,1.56,.64,1) '+(i*35)+'ms both';h.appendChild(s);}"
      + "T.forEach(function(t,i){"
      + "var d=document.createElement('div');d.className='tile';"
      + "d.style.animationDelay=(i*45)+'ms';"
      + "var m=document.createElement('div');m.className='mono';m.style.background=t.c;"
      + "m.textContent=t.n.charAt(0).toUpperCase();"
      + "var n=document.createElement('div');n.className='name';n.textContent=t.n;"
      + "d.appendChild(m);d.appendChild(n);"
      + "d.addEventListener('click',function(){NimbusHome.open(t.u);});"
      + "var lp=null;"
      + "d.addEventListener('touchstart',function(){lp=setTimeout(function(){NimbusHome.remove(t.u);},650);});"
      + "d.addEventListener('touchend',function(){clearTimeout(lp);});"
      + "d.addEventListener('touchmove',function(){clearTimeout(lp);});"
      + "d.addEventListener('contextmenu',function(e){e.preventDefault();NimbusHome.remove(t.u);});"
      + "g.appendChild(d);});"
      + "document.getElementById('f').addEventListener('submit',function(e){"
      + "e.preventDefault();var v=document.getElementById('q').value.trim();if(!v)return;"
      + "var isUrl=v.indexOf('://')>=0||(v.indexOf('.')>0&&v.indexOf(' ')<0);"
      + "NimbusHome.open(isUrl?(v.indexOf('://')>=0?v:'https://'+v):ENG.replace('%s',encodeURIComponent(v)));"
      + "});"
      + "</script></body></html>";

    private HomeContent() {}
}
