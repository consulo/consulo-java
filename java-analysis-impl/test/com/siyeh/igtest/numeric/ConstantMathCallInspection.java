package com.siyeh.igtest.numeric;

public class ConstantMathCallInspection{
    public void foo()
    {
        double v = Math.sin(0.0);
        double v1 = Math.asin(1.0);
        long round = Math.round(2.5);
        long belowMin = Math.abs((long) Integer.MIN_VALUE + 1L);
    }
}
