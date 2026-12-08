package com.siyeh.igtest.threading;

public class ThreadRunInspection
{
    public void foo()
    {
        Runnable runnable = new Runnable()
        {
            public void run()
            {

            }
        };
        Thread thread = new Thread(runnable);
        thread.run();

        MyThread thread2 = new MyThread(runnable);
        thread2.run();
    }
}
