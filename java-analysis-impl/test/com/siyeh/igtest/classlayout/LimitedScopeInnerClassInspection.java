package com.siyeh.igtest.classlayout;

public class LimitedScopeInnerClassInspection {
    public void foo() {
        class MyRunnable implements Runnable {
            public void run() {
            }
        }
        Runnable runnable = new MyRunnable();
        runnable.run();
    }

}
