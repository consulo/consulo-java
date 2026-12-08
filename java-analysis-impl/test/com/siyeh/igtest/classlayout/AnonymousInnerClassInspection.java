package com.siyeh.igtest.classlayout;

public class AnonymousInnerClassInspection {
    public void foo()
    {
        Runnable runnable = new Runnable(){
                    public void run() {
                    }
                };
        runnable.run();
    }
}
