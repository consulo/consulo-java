/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.debugger.impl.ui.breakpoints;

import consulo.ui.CheckBox;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author VISTALL
 * @since 2026-12-31
 */
final class CheckBoxes {
    private CheckBoxes() {
    }

    /**
     * One of the two is always checked: the other one is checked when the last one is unchecked.
     */
    @RequiredUIAccess
    static void keepOneChecked(CheckBox first, CheckBox second) {
        checkWhenUnchecked(first, second);
        checkWhenUnchecked(second, first);
    }

    @RequiredUIAccess
    private static void checkWhenUnchecked(CheckBox source, CheckBox other) {
        source.addValueListener(event -> {
            if (!source.getValueOrError() && !other.getValueOrError()) {
                other.setValue(true);
            }
        });
    }
}
