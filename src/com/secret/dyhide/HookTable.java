package com.secret.dyhide;

import java.util.HashMap;
import java.util.Map;

/**
 * hook 目标表（由 hookmap/*.tsv 自动生成，勿手改）。
 * 重新生成: python3 tools/gen_hooktable.py
 *
 * 换版流程：往 hookmap/ 里加一份 <版本>.tsv，重跑本脚本，编译。
 * 代码不需要改——运行时按宿主版本自动挑对应那份表。
 *
 * 每行: id \t class \t methods(|分隔) \t arity \t note
 * arity = -1 表示不按参数个数过滤
 */
public final class HookTable {

    /** 实际生效的表版本，select() 之后会被改写 */
    public static volatile String VERSION = "41.0.0";

    public static final class Spec {
        public final String id;
        public final String className;
        public final String[] names;
        public final int arity;
        public final String note;

        Spec(String id, String className, String[] names, int arity, String note) {
            this.id = id;
            this.className = className;
            this.names = names;
            this.arity = arity;
            this.note = note;
        }
    }

    private static final Map<String, Spec> MAP = new HashMap<String, Spec>();
    private static String active = null;

    static { select(null); }

    private static final String[] V_41_0_0 = {
"aweme.session.ld\tcom.ss.android.ugc.aweme.im.sdk.module.session.rips.list.BaseSessionListAdapter\tLJLILLLLZI|LLD|LL\t2\t会话列表写入(clear this.B + addAll)",
            "aweme.session.ljl\tcom.ss.android.ugc.aweme.im.sdk.module.session.rips.list.BaseSessionListAdapter\tsetData|justSetData|LJLLILLLL|LJZI\t1\t会话适配器批量设置",
            "aweme.session.rips\tcom.ss.android.ugc.aweme.im.sdk.module.session.rips.list.RipsSessionListAdapter\tsetData|justSetData|LJLLILLLL|LJZI\t1\tRipsSessionListAdapter 覆写 entry（LJLLLLLL 是 TraceLog 参数，勿 hook）",
            "aweme.share.vm\tcom.ss.android.ugc.aweme.im.share.IMSharePanelViewModel\tNF|IA|MD\t1\t分享面板联系人（clear LiveData 后 addAll）",
            "aweme.share.vm.list\tcom.ss.android.ugc.aweme.im.share.IMSharePanelViewModel\tIF|EA|JD\t0\t分享面板取列表（返回 List）",
            "aweme.share.spv2\tcom.ss.android.ugc.aweme.im.sdk.share.panel.viewmodel.SharePanelViewModel\tI8|Mz\t2\t41.0.0 另一条写入路径(List,Z)",
            "aweme.share.spv1\tcom.ss.android.ugc.aweme.im.sdk.share.panel.viewmodel.SharePanelViewModel\tLIZLLL\t1\t41.0.0 另一条写入路径(List)",
            "aweme.share.list\tcom.ss.android.ugc.aweme.im.share.sharelist.IMShareContactsListAdapter\tLJLLLL|LJLJJI|LLIILZL|LLD|LLF|LLILLL\t1\t分享面板 RecyclerView 版",
            "aweme.relation.following\tcom.ss.android.ugc.aweme.following.ui.viewmodel.SelfFollowingRelationViewModel\tMF|HA|LD\t3\t关注列表(List,FollowingItemList,Z)",
            "aweme.relation.follower\tcom.ss.android.ugc.aweme.following.ui.viewmodel.SelfFollowerRelationViewModel\tOF|KA|ND\t3\t粉丝列表(List,X,Z)",
            "aweme.interact.list\tcom.ss.android.ugc.aweme.socialnotice.view.adapter.NotificationAdapterV2\tLJLJJI|LLF|LLD\t1\t互动消息：过滤返回值",
            "aweme.interact.set\tcom.ss.android.ugc.aweme.socialnotice.view.adapter.NotificationAdapterV2\tsetData|LJLLILLLL|LJLLLLLL|LLFZ\t1\t互动消息：过滤入参",
            "aweme.picker\tcom.ss.android.ugc.aweme.im.picker.rips.list.content.PickerAdapter\tLJLJI|LLD|LL\t2\t选人面板(List,Map)",
            "aweme.visitor.convert\tcom.ss.android.ugc.aweme.interaction.profilevisitor.adapter.ProfileVisitorAdapter\tLJLILLLLZI|LL|LJLLLLLL\t3\t访客：转换 List",
            "aweme.visitor.arg\tcom.ss.android.ugc.aweme.interaction.profilevisitor.adapter.ProfileVisitorAdapter\tLJLIIL|LJZI\t3\t访客：入参 List",
            "aweme.visitor.set\tcom.ss.android.ugc.aweme.interaction.profilevisitor.adapter.ProfileVisitorAdapter\tsetData|addData|LJLLI|LJLJLJ\t1\t访客：最终设置",
            "aweme.mate.load\tcom.ss.android.ugc.aweme.mate.matelist.list.MateListDataVM\tQF|MA|OD\t3\t互关页加载(String,List,Continuation)",
            "aweme.mate.record\tcom.ss.android.ugc.aweme.mate.matelist.list.ui.holder.MateListItemHolder\tB3|G3|K3\t3\t互关行绑定(item,int,List)",
            "aweme.familiar.record\tcom.ss.android.ugc.aweme.friends.viewmodel.RawFamiliarFriendsViewModel\tXF|aG|UA|ZA|YD|aE\t-1\t好友池采集(List)",
            "aweme.friend.row\tcom.ss.android.ugc.aweme.friends.friendlist.RawFriendListItemViewHolder\tB3|G3|H3|N3\t2\t好友列表行(User,String)",
            "aweme.profile.tab\tcom.ss.android.ugc.aweme.profile.panda.PandaLiveDynamic\tLJJJLIIL|LJJJJL|LJJJJLI\t-1\t主页标签(User):List",
            "aweme.generic.list\tcom.ss.android.ugc.aweme.common.adapter.BaseAdapter\tLJLLILLLL|LJLLJ|LJLLLL|LJLJLJ\t1\t通用列表适配器（搜索结果等兜底；41.0.0 实测）",
            "aweme.mate.sort\tcom.ss.android.ugc.aweme.mate.matelist.list.simplesort.MateListSimpleSortVM\tLD|MF|HA\t4\t互关/一起看邀请：排序分组入参 List（41.0.0 实测 LD(List,String,Map,X)Z）",
            "aweme.search.list\tcom.ss.android.ugc.aweme.discover.adapter.SearchBaseAdapter\tLJLLILLLL\t1\t搜索列表（用户/视频 tab 基类，41.0.0 实测）"
    };

    private static final String[] TABLES = {
"41.0.0"
    };

    private static String[] rawFor(String v) {
        if ("41.0.0".equals(v)) return V_41_0_0;
        return null;
    }

    /**
     * 按宿主版本选表。精确命中优先；否则取不高于宿主的最新一版；都不满足就用最新一版。
     * @param hostVer "41.0.0(410001)" 或 "41.0.0"，可为 null
     * @return 实际选中的表版本
     */
    public static synchronized String select(String hostVer) {
        String target = "41.0.0";
        String v = normalize(hostVer);
        if (v != null) {
            for (String t : TABLES) {
                if (t.equals(v)) { target = t; break; }
            }
            if (!target.equals(v)) {
                for (String t : TABLES) {
                    if (cmp(t, v) <= 0) { target = t; break; }
                }
            }
        }
        if (target.equals(active)) return VERSION;
        String[] raw = rawFor(target);
        if (raw == null) return VERSION;
        MAP.clear();
        for (String line : raw) {
            try {
                String[] c = line.split("\\t");
                if (c.length < 4) continue;
                String[] names = c[2].split("\\|");
                int arity = -1;
                try { arity = Integer.parseInt(c[3].trim()); } catch (Throwable ignored) {}
                MAP.put(c[0], new Spec(c[0], c[1], names, arity, c.length > 4 ? c[4] : ""));
            } catch (Throwable ignored) {
            }
        }
        active = target;
        VERSION = target;
        return target;
    }

    private static String normalize(String hostVer) {
        if (hostVer == null) return null;
        int p = hostVer.indexOf('(');
        String s = (p >= 0 ? hostVer.substring(0, p) : hostVer).trim();
        StringBuilder sb = new StringBuilder();
        for (String seg : s.split("\\.")) {
            boolean digits = seg.length() > 0;
            for (int i = 0; i < seg.length(); i++) {
                if (!Character.isDigit(seg.charAt(i))) { digits = false; break; }
            }
            if (!digits) break;
            if (sb.length() > 0) sb.append('.');
            sb.append(seg);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** 版本号比较，a > b 返回正数 */
    private static int cmp(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int xi = i < x.length ? Integer.parseInt(x[i]) : 0;
            int yi = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (xi != yi) return xi - yi;
        }
        return 0;
    }

    private HookTable() {}

    public static Spec get(String id) { return id == null ? null : MAP.get(id); }

    public static int size() { return MAP.size(); }

    /** 表里有就用表的，没有就用调用方给的默认值 */
    public static String className(String id, String def) {
        Spec s = get(id);
        return s == null || s.className.isEmpty() ? def : s.className;
    }

    public static String[] names(String id, String[] def) {
        Spec s = get(id);
        return s == null || s.names.length == 0 ? def : s.names;
    }

    public static int arity(String id, int def) {
        Spec s = get(id);
        return s == null || s.arity < 0 ? def : s.arity;
    }
}