package com.siyeh.igtest.migration.unnecessary_boxing;




public class UnnecessaryBoxing {

    Integer foo(String foo, Integer bar) {
        return foo == null ? Integer.valueOf(0) : bar;
    }

    public static void main(String[] args)
    {
        Integer intValue = new Integer(3);
        Long longValue = new Long(3L);
        Long longValue2 = new Long(3);
        Short shortValue = new Short((short)3);
        Double doubleValue = new Double(3.0);
        Float floatValue = new Float(3.0F);
        Byte byteValue = new Byte((byte)3);
        Boolean booleanValue = new Boolean(true);
        Character character = new Character('c');
    }

    Integer foo2(String foo, int bar) {
        return foo == null ? Integer.valueOf(0) : bar;
    }

    void noUnboxing(Object val) {
        if (val == Integer.valueOf(0)) {

        } else if (Integer.valueOf(1) == val) {}
        boolean b = true;
        Boolean.valueOf(b).toString();
    }

    public Integer getBar() {
        return null;
    }

    void doItNow(UnnecessaryBoxing foo) {
        Integer bla = foo == null ? Integer.valueOf(0) : foo.getBar();
    }

    private int i;

    private String s;

    public <T>T get(Class<T> type) {
        if (type == Integer.class) {
            return (T) new Integer(i);
        } else if (type == String.class) {
            return (T) s;
        }
        return null;
    }
}