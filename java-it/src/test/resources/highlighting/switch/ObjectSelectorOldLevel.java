// LANGUAGE_LEVEL: JDK_1_8
class ObjectSelectorOldLevel {
    void test(Object o) {
        switch (<error descr="switch.selector.type.invalid.level">o</error>) {
            default:
                break;
        }
    }
}
