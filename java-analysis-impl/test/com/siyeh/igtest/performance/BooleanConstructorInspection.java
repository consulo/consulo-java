package com.siyeh.igtest.performance;

import java.io.IOException;

public class BooleanConstructorInspection
{
    public BooleanConstructorInspection()
    {
    }

    public void foo() throws IOException
    {
        String x = "true";
        Boolean b0 = new Boolean(true && false);
        Boolean b1 = new Boolean(true);
        Boolean b2 = new Boolean(false);
        Boolean b3 = new Boolean("true");
        Boolean b4 = new Boolean("false");
        Boolean b5 = new Boolean(x);
    }
}