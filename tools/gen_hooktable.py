#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把 hookmap/*.tsv 编译成 HookTable.java（多版本）。

每份 *.tsv 都进产物，运行时按宿主版本自动选表：
  "41.0.0(410001)" → 精确 41.0.0 → 否则取不高于宿主的最新一版 → 否则最新一版

用法:
  python3 tools/gen_hooktable.py              # 全部版本，输出到 src/.../HookTable.java
  python3 tools/gen_hooktable.py --list       # 只打印发现的版本
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
MAPDIR = os.path.join(ROOT, "hookmap")
OUT = os.path.join(ROOT, "src/com/secret/dyhide/HookTable.java")

HEADER = '''package com.secret.dyhide;

import java.util.HashMap;
import java.util.Map;

/**
 * hook 目标表（由 hookmap/*.tsv 自动生成，勿手改）。
 * 重新生成: python3 tools/gen_hooktable.py
 *
 * 换版流程：往 hookmap/ 里加一份 <版本>.tsv，重跑本脚本，编译。
 * 代码不需要改——运行时按宿主版本自动挑对应那份表。
 *
 * 每行: id \\t class \\t methods(|分隔) \\t arity \\t note
 * arity = -1 表示不按参数个数过滤
 */
public final class HookTable {

    /** 实际生效的表版本，select() 之后会被改写 */
    public static volatile String VERSION = "%NEWEST%";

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
'''


def load(path):
    rows = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            cols = line.split("\t")
            if len(cols) < 5:
                continue
            hid, cls, methods, arity = cols[0].strip(), cols[2].strip(), cols[3].strip(), cols[4].strip()
            note = cols[5].strip() if len(cols) > 5 else ""
            rows.append((hid, cls, methods, arity, note))
    return rows


def vkey(name):
    try:
        return [int(x) for x in name.split(".")]
    except Exception:
        return [0]


def versions():
    files = [f for f in os.listdir(MAPDIR) if f.endswith(".tsv")]
    return sorted([f[:-4] for f in files], key=vkey)


def normalize(host_ver):
    """'41.0.0(410001)' -> '41.0.0'"""
    if not host_ver:
        return None
    s = host_ver.split("(")[0].strip()
    parts = []
    for seg in s.split("."):
        if seg.isdigit():
            parts.append(seg)
        else:
            break
    return ".".join(parts) if parts else None


def main():
    if "--list" in sys.argv:
        for v in versions():
            print(v)
        return

    vs = versions()
    if not vs:
        print("hookmap/ 下没有 .tsv")
        return
    newest = vs[-1]

    out = []
    out.append(HEADER.replace("%NEWEST%", newest))

    # 每个版本一个字面量数组
    for v in vs:
        rows = load(os.path.join(MAPDIR, v + ".tsv"))
        const = "V_" + v.replace(".", "_")
        out.append("    private static final String[] %s = {" % const)
        items = ["%s\\t%s\\t%s\\t%s\\t%s" % r for r in rows]
        out.append(",\n            ".join('"%s"' % i.replace('"', '\\"') for i in items))
        out.append("    };")
        out.append("")

    # 版本注册表（从新到旧，便于「取不高于宿主的最新一版」）
    out.append("    private static final String[] TABLES = {")
    out.append(", ".join('"%s"' % v for v in reversed(vs)))
    out.append("    };")
    out.append("")
    out.append("    private static String[] rawFor(String v) {")
    for v in vs:
        out.append('        if ("%s".equals(v)) return V_%s;' % (v, v.replace(".", "_")))
    out.append("        return null;")
    out.append("    }")
    out.append("")

    out.append('''    /**
     * 按宿主版本选表。精确命中优先；否则取不高于宿主的最新一版；都不满足就用最新一版。
     * @param hostVer "41.0.0(410001)" 或 "41.0.0"，可为 null
     * @return 实际选中的表版本
     */
    public static synchronized String select(String hostVer) {
        String target = "%NEWEST%";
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
                String[] c = line.split("\\\\t");
                if (c.length < 4) continue;
                String[] names = c[2].split("\\\\|");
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
        for (String seg : s.split("\\\\.")) {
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
        String[] x = a.split("\\\\.");
        String[] y = b.split("\\\\.");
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
}'''.replace("%NEWEST%", newest))

    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(out))
    print("HookTable.java <- %d 张表 %s -> %s" % (len(vs), ",".join(vs), OUT))


if __name__ == "__main__":
    main()
