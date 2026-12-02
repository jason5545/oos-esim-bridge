package dev.op13.esimbridge;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import android.telephony.UiccPortInfo;
import android.telephony.euicc.EuiccManager;
import android.util.Log;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedModule;

/**
 * 讓 OOS（OxygenOS 16 / TeleService 16.30.0）的「SIM 和 eSIM 卡設定」直接管理可拔 eSIM 卡。
 *
 * 原廠頁面假設 eSIM 是「卡槽 2 經 GPIO 切到機身內建晶片」，總開關關著時 profile 全部變灰，
 * 切換 profile 也會先走 GPIO 流程。這個模組自動偵測哪張卡是可拔 eUICC（UiccCardInfo
 * isEuicc && isRemovable），只對那張卡上的 profile：
 *   1. 列表不變灰（綁定列表時讓 l0.a.n() 回 1）
 *   2. 開／關 profile 直接呼叫系統 EuiccManager（後端是目前綁定的 EuiccService，例如 OpenEUICC），
 *      完成廣播沿用原廠的 EUICC_ENABLE/DISABLE_SUBSCRIPTION_COMPLETE，讓頁面照原本方式收尾
 *   3. 「新增 eSIM」一直顯示；「行動網路」頁的 eSIM 入口照樣出現（isLPAEnabled 當作 true）（原廠就是送標準的 PROVISION_EMBEDDED_SUBSCRIPTION）
 * 不動 GPIO、不動總開關，內建晶片的 profile 照原廠流程。
 *
 * 混淆名稱對照（TeleService 16.30.0，dexdump 核對過）：
 *   b3.e            profile 列表 adapter；欄位 c = ArrayList&lt;za.c&gt;；b(b3.d,int) 綁定
 *   za.c            列表項目；欄位 b = subId (int)
 *   l0.a.n()        回傳 eSIM 總開關狀態（GPIO），列表用它決定是否變灰
 *   esim.settings.n a(boolean open, za.c) 列表開關被按下
 *   EsimSettingsActivity$a  頁面 fragment；Y(int) 顯示進度框、S() 關進度框、f = 新增 eSIM、j = 列表
 *   EsimSettingsControl     x() 依總開關更新畫面；欄位 a = Context、f = fragment
 */
public class Entry extends XposedModule {
    static final String TAG = "EsimBridge";
    static final String PHONE = "com.android.phone";
    static final String ACT_ENABLE = "oplus.intent.action.EUICC_ENABLE_SUBSCRIPTION_COMPLETE";
    static final String ACT_DISABLE = "oplus.intent.action.EUICC_DISABLE_SUBSCRIPTION_COMPLETE";
    // PendingIntent.FLAG_MUTABLE | FLAG_UPDATE_CURRENT，跟原廠一樣
    static final int PI_FLAGS = 0x0A000000;

    private static final ThreadLocal<Object> BIND_ITEM = new ThreadLocal<>();
    private volatile boolean installed;

    // ---------- 進入點 ----------

    static final String OPENEUICC = "im.angry.openeuicc";

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (installed) return;
        String pkg = param.getPackageName();
        if (PHONE.equals(pkg)) {
            installed = true;
            try {
                install(param.getClassLoader());
                log(Log.INFO, TAG, "hooks installed");
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "install failed, page stays stock", t);
            }
        } else if (OPENEUICC.equals(pkg)) {
            installed = true;
            try {
                installOpenEuicc(param.getClassLoader());
            } catch (Throwable t) {
                log(Log.ERROR, TAG, "OpenEUICC hook failed", t);
            }
        }
    }

    /**
     * OpenEUICC 的 shouldIgnoreSlot：只要系統回報有「不可拔的 eUICC」（這支手機 GPIO 切換的內建晶片），
     * 就略過所有可拔卡，系統經 EuiccService 對可拔卡的請求全部回 RESULT_FIRST_USER。
     * 改成：只略過不是 eUICC 的卡槽。已安裝版本（908bde3-priv）經 R8 混淆，方法是
     * OpenEuiccService 裡 static boolean (OpenEuiccService, int)，用簽章找，不寫死名稱。
     */
    private void installOpenEuicc(ClassLoader cl) throws Throwable {
        Class<?> svc = cl.loadClass("im.angry.openeuicc.service.OpenEuiccService");
        Method target = null;
        for (Method m : svc.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class
                    && p.length == 2 && p[0] == svc && p[1] == int.class) {
                if (target != null) throw new IllegalStateException("shouldIgnoreSlot ambiguous");
                target = m;
            }
        }
        if (target == null) throw new NoSuchMethodException("shouldIgnoreSlot not found");
        hook(target).intercept(chain -> {
            Object stock = chain.proceed();
            try {
                Context ctx = (Context) chain.getArg(0);
                int slot = (Integer) chain.getArg(1);
                boolean euicc = false;
                List<UiccCardInfo> cards = ctx.getSystemService(TelephonyManager.class).getUiccCardsInfo();
                if (cards != null) for (UiccCardInfo c : cards) {
                    if (c.getPhysicalSlotIndex() == slot && c.isEuicc()) { euicc = true; break; }
                }
                boolean ignore = !euicc;
                debugOnce("ignore:" + slot + ":" + stock + ":" + ignore,
                        "OpenEUICC shouldIgnoreSlot(" + slot + ") stock=" + stock + " -> " + ignore);
                return ignore;
            } catch (Throwable t) {
                log(Log.WARN, TAG, "shouldIgnoreSlot override failed", t);
                return stock;
            }
        });
        // 908bde3-priv 裡呼叫它的協程 lambda；找不到就算了（只是怕被內嵌）
        for (String c : new String[]{"n6.a0", "n6.b0", "n6.e0", "n6.f0"}) {
            try {
                Method q = cl.loadClass(c).getDeclaredMethod("q", Object.class);
                deoptimize(q);
            } catch (Throwable ignored) {
            }
        }
        log(Log.INFO, TAG, "OpenEUICC hooks installed: " + target.getName());
    }

    private void install(ClassLoader cl) throws Throwable {
        Class<?> adapter = cl.loadClass("b3.e");
        Class<?> holder = cl.loadClass("b3.d");
        Class<?> vh = cl.loadClass("androidx.recyclerview.widget.a2");
        Class<?> item = cl.loadClass("za.c");
        Class<?> switchCb = cl.loadClass("com.android.phone.esim.settings.n");
        Class<?> control = cl.loadClass("com.android.phone.esim.settings.EsimSettingsControl");
        Class<?> l0a = cl.loadClass("l0.a");

        final Field listF = field(adapter, "c");
        final Field subIdF = field(item, "b");
        final Field cbFragF = field(switchCb, "a");
        final Field ctlCtxF = field(control, "a");
        final Field ctlFragF = field(control, "f");

        // 1. 綁定列表時記住目前這一列
        Hooker bind = chain -> {
            Object prev = BIND_ITEM.get();
            try {
                List<?> list = (List<?>) listF.get(chain.getThisObject());
                int pos = (Integer) chain.getArg(1);
                BIND_ITEM.set(list != null && pos >= 0 && pos < list.size() ? list.get(pos) : null);
            } catch (Throwable t) {
                BIND_ITEM.set(null);
            }
            try {
                return chain.proceed();
            } finally {
                BIND_ITEM.set(prev);
            }
        };
        Method bindB = adapter.getDeclaredMethod("b", holder, int.class);
        Method bindBridge = adapter.getDeclaredMethod("onBindViewHolder", vh, int.class);
        Method bindPart = adapter.getDeclaredMethod("onBindViewHolder", vh, int.class, List.class);
        hook(bindB).intercept(bind);
        hook(bindBridge).intercept(bind);
        hook(bindPart).intercept(bind);

        // 2. 這一列在可拔 eUICC 上就不變灰
        Method n = l0a.getDeclaredMethod("n");
        hook(n).intercept(chain -> {
            Object r = chain.proceed();
            Object it = BIND_ITEM.get();
            if (it == null) return r;
            try {
                int subId = subIdF.getInt(it);
                boolean ext = Detector.cardForSub(app(), subId) != null;
                debugOnce("n:" + subId, "n() subId=" + subId + " stock=" + r + " removableEuicc=" + ext);
                if (ext) return Integer.valueOf(1);
            } catch (Throwable t) {
                log(Log.WARN, TAG, "n() check failed", t);
            }
            return r;
        });
        // ART 可能把 n() 內嵌進綁定方法、把 b() 內嵌進 bridge，hook 會被繞過；呼叫端一律去最佳化
        for (Method m : new Method[]{bindB, bindBridge, bindPart}) {
            boolean ok = deoptimize(m);
            log(Log.INFO, TAG, "deoptimize " + m.getName() + "(" + m.getParameterCount() + ") = " + ok);
        }

        // 3. 列表開關：可拔 eUICC 的 profile 直接走 EuiccManager
        hook(switchCb.getDeclaredMethod("a", boolean.class, item)).intercept(chain -> {
            boolean open = (Boolean) chain.getArg(0);
            Object it = chain.getArg(1);
            int subId;
            Detector.Card card;
            try {
                subId = subIdF.getInt(it);
                card = Detector.cardForSub(app(), subId);
            } catch (Throwable t) {
                log(Log.WARN, TAG, "switch check failed, fall back to stock", t);
                return chain.proceed();
            }
            if (card == null) return chain.proceed();
            Object frag = cbFragF.get(chain.getThisObject());
            switchProfile(frag, open, subId, card);
            return null;
        });

        // 4. isLPAEnabled：原廠只認 Google／OPLUS 的 EuiccService，換成 OpenEUICC 就回 false，
        //    「行動網路」頁的 eSIM 入口跟著消失。有可拔 eUICC 時當作 true。
        Class<?> euiccDemand = cl.loadClass("com.android.phone.esim.ability.g");
        hook(euiccDemand.getDeclaredMethod("i")).intercept(chain -> {
            Object r = chain.proceed();
            if (Boolean.TRUE.equals(r)) return r;
            try {
                if (Detector.hasRemovableEuicc(app())) return Boolean.TRUE;
            } catch (Throwable t) {
                log(Log.WARN, TAG, "isLPAEnabled check failed", t);
            }
            return r;
        });

        // 5. 依總開關更新畫面之後，有可拔 eUICC 就把「新增 eSIM」和列表打開
        //    x() 依總開關更新畫面、y() 重新整理列表，兩個都會把列表 Preference 設成 m()==1；
        //    Preference 停用時會把底下每一列都設成停用，所以兩個之後都要補開。
        Hooker reopen = chain -> {
            Object r = chain.proceed();
            try {
                Context ctx = (Context) ctlCtxF.get(chain.getThisObject());
                if (!Detector.hasRemovableEuicc(ctx)) return r;
                Object frag = ctlFragF.get(chain.getThisObject());
                if (frag == null) return r;
                if ("x".equals(chain.getExecutable().getName())) {
                    Object add = field(frag.getClass(), "f").get(frag);
                    if (add != null) call(add, "setVisible", new Class<?>[]{boolean.class}, true);
                    // 沒有內建晶片時藏起總開關（它只會把卡槽 2 切到不存在的晶片）。
                    // GPIO 目前是 1 時不藏，留著讓人關回來。
                    Object master = field(frag.getClass(), "e").get(frag);
                    if (master != null && Detector.noInternalChip() && gpioStatus() == 0) {
                        call(master, "setVisible", new Class<?>[]{boolean.class}, false);
                        debugOnce("hideMaster", "eSIM master switch hidden (no internal chip EID, gpio=0)");
                    }
                }
                Object list = field(frag.getClass(), "j").get(frag);
                if (list != null) call(list, "setEnabled", new Class<?>[]{boolean.class}, true);
            } catch (Throwable t) {
                log(Log.WARN, TAG, chain.getExecutable().getName() + "() post-update failed", t);
            }
            return r;
        };
        hook(control.getDeclaredMethod("x")).intercept(reopen);
        hook(control.getDeclaredMethod("y")).intercept(reopen);

        // 8. 編輯模式：原廠只在總開關開著時顯示「編輯／取消」。點它走 frag.Q(!edit)，本身沒檢查總開關，
        //    所以只要在 Q()、x()、y() 之後把文字補回來，進出編輯模式、刪除圖示都照原廠。
        Class<?> fragCls = cl.loadClass("com.android.phone.esim.settings.EsimSettingsActivity$a");
        hook(fragCls.getDeclaredMethod("Q", boolean.class)).intercept(chain -> {
            Object r = chain.proceed();
            fixEditTitle(chain.getThisObject());
            return r;
        });
        Hooker editTitleAfterRefresh = chain -> {
            Object r = chain.proceed();
            try {
                fixEditTitle(ctlFragF.get(chain.getThisObject()));
            } catch (Throwable ignored) {
            }
            return r;
        };
        hook(control.getDeclaredMethod("x")).intercept(editTitleAfterRefresh);
        hook(control.getDeclaredMethod("y")).intercept(editTitleAfterRefresh);

        // 9. 刪除：原廠流程是 確認框 → 進度框 → ability.c.k(subId) 啟動刪除任務 → 任務結束後 q() 關進度框並重整。
        //    原廠任務在總開關關著（GPIO 0）時什麼都不做。可拔卡上的 profile 改成：
        //    EuiccManager.createForCardId(card).deleteSubscription，完成廣播沿用原廠的 EUICC_DELETE_SUBSCRIPTION_COMPLETE
        //    （頁面照原廠顯示成功或失敗），在背景執行緒等完成廣播再回去，q() 收尾的時機跟原廠一樣。
        Class<?> taskImpl = cl.loadClass("com.android.phone.esim.ability.c");
        hook(taskImpl.getDeclaredMethod("k", int.class)).intercept(chain -> {
            int subId = (Integer) chain.getArg(0);
            Detector.Card card;
            try {
                card = Detector.cardForSub(app(), subId);
            } catch (Throwable t) {
                return chain.proceed();
            }
            if (card == null) return chain.proceed();
            deleteProfile(subId, card);
            return null;
        });

        // 6. 上面「SIM 卡」區：原廠只列實體卡，卡槽裡是可拔 eUICC 的 profile 時顯示「無 SIM 卡」。
        //    b.n(Context) 產生這個列表（za.d：a=卡槽、b=號碼、c=SimStatus、d=subId、e=名稱），
        //    把 NOT_INSERTED 的卡槽換成該卡槽目前啟用的 eSIM profile。
        Class<?> simData = cl.loadClass("com.android.phone.esim.ability.b");
        Class<?> simRow = cl.loadClass("za.d");
        Class<?> simStatus = cl.loadClass("com.module_decoupling.esim.SimStatus");
        final Field rowSlotF = field(simRow, "a");
        final Field rowStatusF = field(simRow, "c");
        final Object stEnabled = field(simStatus, "a").get(null);   // INSERTED_AND_ENABLED
        final Object stAbsent = field(simStatus, "c").get(null);    // NOT_INSERTED
        final java.lang.reflect.Constructor<?> rowCtor = simRow.getDeclaredConstructor(
                Integer.class, int.class, CharSequence.class, String.class, simStatus);
        rowCtor.setAccessible(true);
        hook(simData.getDeclaredMethod("n", Context.class)).intercept(chain -> {
            Object r = chain.proceed();
            try {
                @SuppressWarnings("unchecked")
                List<Object> rows = (List<Object>) r;
                if (rows == null) return r;
                Context ctx = app();
                for (int i = 0; i < rows.size(); i++) {
                    Object row = rows.get(i);
                    if (rowStatusF.get(row) != stAbsent) continue;
                    int slot = rowSlotF.getInt(row);
                    SubscriptionInfo si = Detector.activeRemovableEsimOnSlot(ctx, slot);
                    if (si == null) continue;
                    rows.set(i, rowCtor.newInstance(si.getSubscriptionId(), slot, si.getDisplayName(),
                            si.getNumber(), stEnabled));
                    debugOnce("slot:" + slot + ":" + si.getSubscriptionId(),
                            "SIM list slot " + slot + " -> eSIM subId=" + si.getSubscriptionId());
                }
            } catch (Throwable t) {
                log(Log.WARN, TAG, "SIM list patch failed", t);
            }
            return r;
        });

        // 7. 那一列的開關（原廠是停用實體卡）：換成停用這個 eSIM profile，跟下面 eSIM 列表關掉一樣
        Class<?> simCb = cl.loadClass("com.android.phone.esim.settings.o");
        final Field simCbFragF = field(simCb, "a");
        final Field rowSubIdF = field(simRow, "d");
        hook(simCb.getDeclaredMethod("a", simRow)).intercept(chain -> {
            Object row = chain.getArg(0);
            int subId;
            Detector.Card card;
            try {
                subId = rowSubIdF.getInt(row);
                card = Detector.cardForSub(app(), subId);
            } catch (Throwable t) {
                return chain.proceed();
            }
            if (card == null) return chain.proceed();
            boolean enabledNow = rowStatusF.get(row) == stEnabled;
            switchProfile(simCbFragF.get(chain.getThisObject()), !enabledNow, subId, card);
            return null;
        });
    }

    static final String ACT_DELETE = "oplus.intent.action.EUICC_DELETE_SUBSCRIPTION_COMPLETE";

    /** 有可拔 eUICC、列表不空時，把「編輯／取消」補回來（原廠只在總開關開著時顯示）。 */
    void fixEditTitle(Object frag) {
        if (frag == null) return;
        try {
            Context ctx = app();
            if (!Detector.hasRemovableEuicc(ctx)) return;
            Object adapter = field(frag.getClass(), "k").get(frag);
            if (adapter == null) return;
            List<?> list = (List<?>) field(adapter.getClass(), "c").get(adapter);
            if (list == null || list.isEmpty()) return;
            boolean editing = field(adapter.getClass(), "e").getBoolean(adapter);
            int res = ctx.getResources().getIdentifier(editing ? "esim_cancel" : "esim_edit", "string", PHONE);
            Object cat = field(frag.getClass(), "i").get(frag);
            if (cat == null || res == 0) return;
            call(cat, "m", new Class<?>[]{String.class}, ctx.getString(res));
        } catch (Throwable t) {
            log(Log.WARN, TAG, "fixEditTitle failed", t);
        }
    }

    /**
     * 刪除可拔卡上的 profile。完成廣播直接用原廠頁面在聽的 EUICC_DELETE_SUBSCRIPTION_COMPLETE，
     * 另外自己也聽同一個廣播，在背景執行緒等它（最多 90 秒），讓原廠的 q() 在刪完之後才關進度框。
     */
    private void deleteProfile(int subId, Detector.Card card) throws Exception {
        Context ctx = app();
        log(Log.INFO, TAG, "delete subId=" + subId + " card=" + card);
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final int[] code = {Integer.MIN_VALUE};
        android.content.BroadcastReceiver waiter = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                code[0] = getResultCode();
                done.countDown();
            }
        };
        boolean background = android.os.Looper.myLooper() != android.os.Looper.getMainLooper();
        if (background) {
            ctx.registerReceiver(waiter, new android.content.IntentFilter(ACT_DELETE), Context.RECEIVER_NOT_EXPORTED);
        }
        try {
            EuiccManager em = ctx.getSystemService(EuiccManager.class).createForCardId(card.cardId);
            Intent intent = new Intent(ACT_DELETE).setPackage(PHONE);
            em.deleteSubscription(subId, PendingIntent.getBroadcast(ctx, 0, intent, PI_FLAGS));
            if (background) {
                boolean ok = done.await(90, java.util.concurrent.TimeUnit.SECONDS);
                log(Log.INFO, TAG, "delete subId=" + subId + (ok ? " result=" + code[0] : " timed out"));
            }
        } finally {
            if (background) {
                try {
                    ctx.unregisterReceiver(waiter);
                } catch (Throwable ignored) {
                }
            }
            Detector.invalidate();
        }
    }

    private void switchProfile(Object frag, boolean open, int subId, Detector.Card card) throws Exception {
        Context ctx = app();
        log(Log.INFO, TAG, "switch open=" + open + " subId=" + subId + " card=" + card);
        try {
            int res = ctx.getResources().getIdentifier(
                    open ? "sim_enabler_enabling" : "sim_enabler_disabling", "string", PHONE);
            if (frag != null && res != 0) call(frag, "Y", new Class<?>[]{int.class}, res);

            EuiccManager em = ctx.getSystemService(EuiccManager.class).createForCardId(card.cardId);
            Intent done = new Intent(open ? ACT_ENABLE : ACT_DISABLE).setPackage(PHONE);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, done, PI_FLAGS);
            em.switchToSubscription(open ? subId : SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                    card.portIndex, pi);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "switchToSubscription failed", t);
            try {
                if (frag != null) call(frag, "S", new Class<?>[0]);
            } catch (Throwable ignored) {
            }
            Toast.makeText(ctx, "eSIM 切換失敗：" + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
        }
        Detector.invalidate();
    }

    // ---------- 工具 ----------

    interface Hooker extends io.github.libxposed.api.XposedInterface.Hooker {
    }

    private final java.util.Set<String> logged = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** 同一個 key 只記一次，避免列表每次重繪都洗日誌。 */
    void debugOnce(String key, String msg) {
        if (logged.add(key)) log(Log.INFO, TAG, msg);
    }

    static String sysprop(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (String) sp.getMethod("get", String.class, String.class).invoke(null, key, "");
        } catch (Throwable t) {
            return "";
        }
    }

    /** 內建 eSIM 的 GPIO 狀態；讀不到回 -1。 */
    static int gpioStatus() {
        try {
            return Integer.parseInt(sysprop("persist.vendor.oplus.radio.esim.gpio.status").trim());
        } catch (Throwable t) {
            return -1;
        }
    }

    static Context app() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        return (Context) at.getMethod("currentApplication").invoke(null);
    }

    static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(c.getName() + "." + name);
    }

    static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
            try {
                Method m = k.getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m.invoke(o, args);
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(o.getClass().getName() + "." + name);
    }

    /** 自動偵測可拔 eUICC：UiccCardInfo.isEuicc() && isRemovable()。結果快取 3 秒。 */
    static final class Detector {
        static final class Card {
            final int cardId, physicalSlot, portIndex;

            Card(int cardId, int physicalSlot, int portIndex) {
                this.cardId = cardId;
                this.physicalSlot = physicalSlot;
                this.portIndex = portIndex;
            }

            @Override
            public String toString() {
                return "{cardId=" + cardId + ", slot=" + physicalSlot + ", port=" + portIndex + "}";
            }
        }

        private static long stamp;
        private static boolean cardsLogged;
        private static List<UiccCardInfo> cards;
        private static List<SubscriptionInfo> subs;

        static synchronized void invalidate() {
            stamp = 0;
        }

        private static synchronized void refresh(Context ctx) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (cards != null && now - stamp < 3000) return;
            TelephonyManager tm = ctx.getSystemService(TelephonyManager.class);
            SubscriptionManager sm = ctx.getSystemService(SubscriptionManager.class);
            cards = tm.getUiccCardsInfo();
            subs = allSubs(sm);
            stamp = now;
            if (!cardsLogged && cards != null) {
                cardsLogged = true;
                StringBuilder sb = new StringBuilder("UiccCardsInfo:");
                for (UiccCardInfo c : cards)
                    sb.append(" [slot=").append(c.getPhysicalSlotIndex()).append(" cardId=").append(c.getCardId())
                            .append(" euicc=").append(c.isEuicc()).append(" removable=").append(c.isRemovable()).append(']');
                Log.i(TAG, sb.toString());
            }
        }

        /** getAvailableSubscriptionInfoList 是 @SystemApi，SDK 編譯不到，用反射（com.android.phone 有權限）。 */
        @SuppressWarnings("unchecked")
        private static List<SubscriptionInfo> allSubs(SubscriptionManager sm) {
            for (String n : new String[]{"getAvailableSubscriptionInfoList", "getAllSubscriptionInfoList"}) {
                try {
                    Object r = SubscriptionManager.class.getMethod(n).invoke(sm);
                    if (r != null) return (List<SubscriptionInfo>) r;
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        /**
         * 判斷機身有沒有內建 eSIM 晶片：OPLUS 在 GPIO 切到內建晶片、讀到 EID 時會把它存進
         * reserve 分區（engineer data 1000144/1000145），開機時讀回 persist.sys.oplus.radio.esim.eid。
         * 這個值是空的，代表從來沒讀到過內建晶片（PJZ110 硬體沒有）。
         */
        static boolean noInternalChip() {
            return sysprop("persist.sys.oplus.radio.esim.eid").trim().isEmpty();
        }

        static synchronized boolean hasRemovableEuicc(Context ctx) {
            refresh(ctx);
            if (cards == null) return false;
            for (UiccCardInfo c : cards) if (c.isEuicc() && c.isRemovable()) return true;
            return false;
        }

        /** 這個實體卡槽裡、可拔 eUICC 上目前啟用的 profile。 */
        static synchronized SubscriptionInfo activeRemovableEsimOnSlot(Context ctx, int slot) {
            refresh(ctx);
            if (subs == null) return null;
            for (SubscriptionInfo s : subs) {
                if (s.getSimSlotIndex() != slot || !s.isEmbedded()) continue;
                if (cardForSub(ctx, s.getSubscriptionId()) != null) return s;
            }
            return null;
        }

        static synchronized Card cardForSub(Context ctx, int subId) {
            refresh(ctx);
            if (cards == null || subs == null) return null;
            SubscriptionInfo si = null;
            for (SubscriptionInfo s : subs) if (s.getSubscriptionId() == subId) { si = s; break; }
            if (si == null || !si.isEmbedded()) return null;
            for (UiccCardInfo c : cards) {
                if (!c.isEuicc() || !c.isRemovable() || c.getCardId() != si.getCardId()) continue;
                int port = 0;
                if (si.getPortIndex() >= 0) {
                    port = si.getPortIndex();
                } else {
                    for (UiccPortInfo p : c.getPorts()) { port = p.getPortIndex(); break; }
                }
                return new Card(c.getCardId(), c.getPhysicalSlotIndex(), port);
            }
            return null;
        }
    }
}
