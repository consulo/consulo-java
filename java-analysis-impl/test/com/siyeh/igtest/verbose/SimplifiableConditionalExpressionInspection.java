package com.siyeh.igtest.verbose;

public class SimplifiableConditionalExpressionInspection {
    public void foo()
    {
        boolean a = bar();
        boolean b = bar();
        boolean i = a ? b : true;
        boolean j = a ? true : b;
        boolean k = a ? b : false;
        boolean l = a ? false : b;
    }

    private boolean bar(){
        return true;
    }
}
