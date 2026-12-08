class D {
    void f( String aktualnaMena, boolean tisice) {
        boolean sss = aktualnaMena == null || aktualnaMena.equals("SSS") <caret>? tisice : false;
    }
}