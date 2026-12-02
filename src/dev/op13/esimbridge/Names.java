package dev.op13.esimbridge;

import android.content.Context;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * TeleService（com.android.phone）混淆名稱對照表。每個 OxygenOS 大版本一份，用 dexdump 核對過。
 * 載入時依序試，所有類別、欄位、方法都找得到的那份才採用；都對不上就不掛 hook，頁面維持原廠。
 *
 * 加新版本：照 README「新版本怎麼對名稱」找出每一項，在 TABLES 加一份。
 */
final class Names {
    final String label;

    // eSIM profile 列表
    String adapter;          // profile 列表 adapter
    String holder;           // adapter 的 ViewHolder
    String viewHolderBase;   // androidx RecyclerView.ViewHolder（混淆後）
    String adapterBind;      // adapter 綁定方法 (holder, int)
    String adapterList;      // adapter 欄位：ArrayList<profile item>
    String adapterEdit;      // adapter 欄位：是否在編輯模式
    String item;             // profile item
    String itemSubId;        // item 欄位：subId (int)
    String gpioClass;        // 回傳總開關（GPIO）狀態的 static Integer 方法所在類別
    String gpioMethod;
    String switchCb;         // 列表開關回呼
    String switchCbFrag;     // 回呼欄位：fragment

    // 頁面控制器、fragment
    String control;
    String ctlCtx;           // Context
    String ctlFrag;          // fragment
    String ctlRefreshSwitch; // 依總開關更新畫面（log: changeEnableEsimSwitch type:3）
    String ctlRefreshList;   // 重整 profile 列表（log: refreshEsimList()）
    String frag;
    String fragMaster;       // 總開關 COUISwitchPreference
    String fragAdd;          // 「新增 eSIM」
    String fragEditCat;      // profile 列表的 COUIPreferenceCategory（右側「編輯／取消」）
    String fragList;         // profile 列表的 RecyclerViewPreference
    String fragAdapter;      // profile 列表 adapter
    String fragShowProgress; // (int 字串資源) 顯示進度框
    String fragDismissProgress; // () 關進度框（log: dismissProcessDialog:）
    String fragSetEdit;      // (boolean) 進出編輯模式
    String categorySetText;  // COUIPreferenceCategory 設定右側文字 (String)

    // 其他
    String euiccDemand;
    String isLpaEnabled;     // ()Z（log: isLPAEnabled: ）
    String taskImpl;
    String taskDelete;       // (int subId) 啟動刪除任務（"delete_task"）
    String simData;
    String simList;          // (Context) ArrayList<SIM 列> 上面「SIM 卡」區
    String simRow;           // SIM 列（a=卡槽、b=號碼、c=SimStatus、d=subId、e=名稱）
    String simCb;            // SIM 列開關回呼
    String simCbFrag;

    Names(String label) {
        this.label = label;
    }

    static final Names V16;
    static final Names V17;

    static {
        // OxygenOS 16.0.10.600，TeleService 16.30.0
        Names a = new Names("TeleService 16.30.0");
        a.adapter = "b3.e";
        a.holder = "b3.d";
        a.viewHolderBase = "androidx.recyclerview.widget.a2";
        a.adapterBind = "b";
        a.adapterList = "c";
        a.adapterEdit = "e";
        a.item = "za.c";
        a.itemSubId = "b";
        a.gpioClass = "l0.a";
        a.gpioMethod = "n";
        a.switchCb = "com.android.phone.esim.settings.n";
        a.switchCbFrag = "a";
        a.control = "com.android.phone.esim.settings.EsimSettingsControl";
        a.ctlCtx = "a";
        a.ctlFrag = "f";
        a.ctlRefreshSwitch = "x";
        a.ctlRefreshList = "y";
        a.frag = "com.android.phone.esim.settings.EsimSettingsActivity$a";
        a.fragMaster = "e";
        a.fragAdd = "f";
        a.fragEditCat = "i";
        a.fragList = "j";
        a.fragAdapter = "k";
        a.fragShowProgress = "Y";
        a.fragDismissProgress = "S";
        a.fragSetEdit = "Q";
        a.categorySetText = "m";
        a.euiccDemand = "com.android.phone.esim.ability.g";
        a.isLpaEnabled = "i";
        a.taskImpl = "com.android.phone.esim.ability.c";
        a.taskDelete = "k";
        a.simData = "com.android.phone.esim.ability.b";
        a.simList = "n";
        a.simRow = "za.d";
        a.simCb = "com.android.phone.esim.settings.o";
        a.simCbFrag = "a";
        V16 = a;

        // OxygenOS 17.0.0.102，TeleService 17.7.10
        Names b = new Names("TeleService 17.7.10");
        b.adapter = "w2.d";
        b.holder = "w2.c";
        b.viewHolderBase = "androidx.recyclerview.widget.e2";
        b.adapterBind = "b";
        b.adapterList = "c";
        b.adapterEdit = "e";
        b.item = "xb.d";
        b.itemSubId = "b";
        b.gpioClass = "xb.b";
        b.gpioMethod = "h";
        b.switchCb = "com.android.phone.esim.settings.n";
        b.switchCbFrag = "a";
        b.control = "com.android.phone.esim.settings.EsimSettingsControl";
        b.ctlCtx = "a";
        b.ctlFrag = "f";
        b.ctlRefreshSwitch = "x";
        b.ctlRefreshList = "y";
        b.frag = "com.android.phone.esim.settings.EsimSettingsActivity$a";
        b.fragMaster = "e";
        b.fragAdd = "f";
        b.fragEditCat = "i";
        b.fragList = "j";
        b.fragAdapter = "k";
        b.fragShowProgress = "a0";
        b.fragDismissProgress = "U";
        b.fragSetEdit = "S";
        b.categorySetText = "l";
        b.euiccDemand = "com.android.phone.esim.ability.g";
        b.isLpaEnabled = "h";
        b.taskImpl = "com.android.phone.esim.ability.c";
        b.taskDelete = "k";
        b.simData = "com.android.phone.esim.ability.b";
        b.simList = "n";
        b.simRow = "xb.e";
        b.simCb = "com.android.phone.esim.settings.o";
        b.simCbFrag = "a";
        V17 = b;
    }

    static final Names[] TABLES = {V16, V17};

    /** 解析後的反射物件。任何一項找不到，建構時就丟例外。 */
    static final class Resolved {
        final String label;
        final Class<?> adapter, item, switchCb, control, frag, simRow, simCb;
        final Field adapterList, adapterEdit, itemSubId, switchCbFrag, ctlCtx, ctlFrag;
        final Field fragMaster, fragAdd, fragEditCat, fragList, fragAdapter;
        final Field rowSlot, rowStatus, rowSubId, simCbFrag;
        final Method bindHolder, bindBridge, bindPart, gpioMethod, switchCbMethod;
        final Method ctlRefreshSwitch, ctlRefreshList, fragShowProgress, fragDismissProgress, fragSetEdit;
        final Method categorySetText, isLpaEnabled, taskDelete, simList, simCbMethod;
        final Constructor<?> rowCtor;
        final Object stEnabled, stAbsent;

        Resolved(Names n, ClassLoader cl) throws Exception {
            label = n.label;
            adapter = cl.loadClass(n.adapter);
            Class<?> holder = cl.loadClass(n.holder);
            Class<?> vh = cl.loadClass(n.viewHolderBase);
            item = cl.loadClass(n.item);
            switchCb = cl.loadClass(n.switchCb);
            control = cl.loadClass(n.control);
            frag = cl.loadClass(n.frag);
            simRow = cl.loadClass(n.simRow);
            simCb = cl.loadClass(n.simCb);
            Class<?> simStatus = cl.loadClass("com.module_decoupling.esim.SimStatus");
            Class<?> category = cl.loadClass("com.coui.appcompat.preference.COUIPreferenceCategory");

            adapterList = typed(adapter, n.adapterList, java.util.ArrayList.class);
            adapterEdit = typed(adapter, n.adapterEdit, boolean.class);
            itemSubId = typed(item, n.itemSubId, int.class);
            switchCbFrag = typed(switchCb, n.switchCbFrag, frag);
            ctlCtx = typed(control, n.ctlCtx, Context.class);
            ctlFrag = Entry.field(control, n.ctlFrag);
            fragMaster = typed(frag, n.fragMaster, cl.loadClass("com.coui.appcompat.preference.COUISwitchPreference"));
            fragAdd = typed(frag, n.fragAdd, cl.loadClass("com.coui.appcompat.preference.COUIPreference"));
            fragEditCat = typed(frag, n.fragEditCat, category);
            fragList = typed(frag, n.fragList, cl.loadClass("com.android.phone.esim.widget.RecyclerViewPreference"));
            fragAdapter = typed(frag, n.fragAdapter, adapter);
            rowSlot = typed(simRow, "a", int.class);
            rowStatus = typed(simRow, "c", simStatus);
            rowSubId = typed(simRow, "d", int.class);
            simCbFrag = typed(simCb, n.simCbFrag, frag);

            bindHolder = method(adapter, n.adapterBind, void.class, holder, int.class);
            bindBridge = method(adapter, "onBindViewHolder", void.class, vh, int.class);
            bindPart = method(adapter, "onBindViewHolder", void.class, vh, int.class, List.class);
            gpioMethod = method(cl.loadClass(n.gpioClass), n.gpioMethod, Integer.class);
            switchCbMethod = method(switchCb, "a", void.class, boolean.class, item);
            ctlRefreshSwitch = method(control, n.ctlRefreshSwitch, void.class);
            ctlRefreshList = method(control, n.ctlRefreshList, void.class);
            fragShowProgress = method(frag, n.fragShowProgress, void.class, int.class);
            fragDismissProgress = method(frag, n.fragDismissProgress, void.class);
            fragSetEdit = method(frag, n.fragSetEdit, void.class, boolean.class);
            categorySetText = method(category, n.categorySetText, void.class, String.class);
            isLpaEnabled = method(cl.loadClass(n.euiccDemand), n.isLpaEnabled, boolean.class);
            taskDelete = method(cl.loadClass(n.taskImpl), n.taskDelete, void.class, int.class);
            simList = method(cl.loadClass(n.simData), n.simList, java.util.ArrayList.class, Context.class);
            simCbMethod = method(simCb, "a", void.class, simRow);

            rowCtor = simRow.getDeclaredConstructor(Integer.class, int.class, CharSequence.class, String.class, simStatus);
            rowCtor.setAccessible(true);
            stEnabled = Entry.field(simStatus, "a").get(null);  // INSERTED_AND_ENABLED
            stAbsent = Entry.field(simStatus, "c").get(null);   // NOT_INSERTED
            if (!"INSERTED_AND_ENABLED".equals(String.valueOf(stEnabled))
                    || !"NOT_INSERTED".equals(String.valueOf(stAbsent))) {
                throw new IllegalStateException("SimStatus order changed: " + stEnabled + "/" + stAbsent);
            }
        }

        private static Field typed(Class<?> c, String name, Class<?> type) throws NoSuchFieldException {
            Field f = Entry.field(c, name);
            if (!type.isAssignableFrom(f.getType())) {
                throw new NoSuchFieldException(c.getName() + "." + name + " is " + f.getType().getName()
                        + ", expected " + type.getName());
            }
            return f;
        }

        private static Method method(Class<?> c, String name, Class<?> ret, Class<?>... params)
                throws NoSuchMethodException {
            Method m = c.getDeclaredMethod(name, params);
            if (m.getReturnType() != ret) {
                throw new NoSuchMethodException(c.getName() + "." + name + " returns " + m.getReturnType().getName());
            }
            m.setAccessible(true);
            return m;
        }
    }

    /** 依序試每份對照表，回傳第一份完全對得上的；都不行回 null，並把原因寫進 errors。 */
    static Resolved resolve(ClassLoader cl, StringBuilder errors) {
        for (Names n : TABLES) {
            try {
                return new Resolved(n, cl);
            } catch (Throwable t) {
                errors.append(n.label).append(": ").append(t).append('\n');
            }
        }
        return null;
    }
}
