package com.secret.dyhide.bridge;

import java.lang.reflect.Member;

/** 与旧版 MethodHookParam 同形的参数对象：args / thisObject / method / result。 */
public final class Param {

    public Object[] args;
    public Object thisObject;
    public Member method;

    Object result;
    private boolean resultSet;
    Throwable throwable;

    public Object getResult() { return result; }

    public void setResult(Object r) {
        result = r;
        resultSet = true;
    }

    public boolean hasResult() { return resultSet; }

    public Throwable getThrowable() { return throwable; }

    public void setThrowable(Throwable t) { throwable = t; }

    public boolean hasThrowable() { return throwable != null; }

    /** 供桥接内部写回 invoke 结果，不标记为“已改写” */
    void setRawResult(Object r) {
        result = r;
    }
}
