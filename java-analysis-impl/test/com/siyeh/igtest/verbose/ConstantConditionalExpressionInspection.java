package com.siyeh.igtest.verbose;

public class ConstantConditionalExpressionInspection {
    public void foo()
    {
        int i = true ? 3 : 4;
        int j = false ? 3 : 4;
    }
}
