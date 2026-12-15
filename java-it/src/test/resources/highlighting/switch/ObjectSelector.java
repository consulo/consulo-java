class ObjectSelector {
    String statement(Object o) {
        switch (o) {
            case String s -> {
                return s;
            }
            case Integer i when i > 0 -> {
                return "positive";
            }
            case null, default -> {
                return "other";
            }
        }
    }

    String expression(Object o) {
        return switch (o) {
            case String s -> s;
            case int[] array -> "array";
            case Object other -> "other";
        };
    }

    record Point(int x, int y) {
    }

    int record(Object o) {
        return switch (o) {
            case Point(int x, int y) -> x + y;
            default -> 0;
        };
    }
}
