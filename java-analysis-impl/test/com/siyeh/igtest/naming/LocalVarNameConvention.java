package com.siyeh.igtest.naming;

public class LocalVarNameConvention
{
    public LocalVarNameConvention()
    {
    }

    public int foobar()
    {
        int x32 = 0;
        int loooooooooooooooooooooooooooooooooooooooooooooooongvarName = x32;
        return loooooooooooooooooooooooooooooooooooooooooooooooongvarName;
    }
}
