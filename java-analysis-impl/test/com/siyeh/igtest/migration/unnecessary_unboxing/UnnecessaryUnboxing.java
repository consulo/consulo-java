package com.siyeh.igtest.migration.unnecessary_unboxing;




public class UnnecessaryUnboxing {


    private void test1(Integer intValue, Long longValue,
                       Byte shortValue, Double doubleValue,
                       Float floatValue, Long byteValue,
                       Boolean booleanValue, Character character) {
        int bareIntValue = intValue.intValue();
        long bareLongValue = longValue.longValue();
        short bareShortValue = shortValue.shortValue();
        double bareDoubleValue = doubleValue.doubleValue();
        float bareFloatValue = floatValue.floatValue();
        byte bareByteValue = byteValue.byteValue();
        boolean bareBooleanValue = booleanValue.booleanValue();
        char bareCharValue = character.charValue();
    }

    Integer foo2(String foo, Integer bar) {
        return foo == null ? Integer.valueOf(0) : bar.intValue();
    }

    Integer foo3(String foo, Integer bar) {
        return foo == null ? 0 : bar.intValue();
    }

    UnnecessaryUnboxing(Object object) {}
    UnnecessaryUnboxing(long l) {}

    void user(Long l) {
        new UnnecessaryUnboxing(l.longValue());
    }
}