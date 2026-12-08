package com.microsoft.jfr;

import javax.management.openmbean.*;
import java.util.Map;

class OpenDataUtils {

    private OpenDataUtils() {
    }

    /**
     * Convert the Map to TabularData
     * @param options A map of key-value pairs.
     * @return TabularData
     * @throws OpenDataException Can only be raised if there is a bug in this code.
     */
    static TabularData makeOpenData( Map<String, String> options) throws OpenDataException {
        // Copied from newrelic-jfr-core
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String typeName = "java.util.Map<java.lang.String, java.lang.String>";
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String[] itemNames = new String[]{"key", "value"};
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
OpenType<?>[] openTypes = new OpenType[]{SimpleType.STRING, SimpleType.STRING};
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
CompositeType rowType = new CompositeType(typeName, typeName, itemNames, itemNames, openTypes);
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TabularType tabularType = new TabularType(typeName, typeName, rowType, new String[]{"key"});
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TabularDataSupport table = new TabularDataSupport(tabularType);

        for (Map.Entry<String, String> entry : options.entrySet()) {
            Object[] itemValues = {entry.getKey(), entry.getValue()};
            CompositeData element = new CompositeDataSupport(rowType, itemNames, itemValues);
            table.put(element);
        }
        return table;
    }
}
