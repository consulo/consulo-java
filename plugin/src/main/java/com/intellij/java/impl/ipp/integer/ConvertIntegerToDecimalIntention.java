/*
 * Copyright 2003-2009 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.integer;

import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiType;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.localize.LocalizeValue;

import java.util.List;

@ExtensionImpl
public class ConvertIntegerToDecimalIntention extends ConvertNumberIntentionBase {
    @Override
    public String getId() {
        return "java.ConvertIntegerToDecimalIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupNumbers()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.convertIntegerToDecimalDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.convertIntegerToDecimalBefore(),
            JavaIntentionLocalize.convertIntegerToDecimalAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.convertIntegerToDecimalIntentionName();
    }

    @Override
    public PsiElementPredicate getElementPredicate() {
        return new ConvertIntegerToDecimalPredicate();
    }

    @Override
    protected String convertValue(Number value, PsiType type, boolean negated) {
        if (PsiType.INT.equals(type)) {
            int intValue = negated ? -value.intValue() : value.intValue();
            return Integer.toString(intValue);
        }
        else if (PsiType.LONG.equals(type)) {
            long longValue = negated ? -value.longValue() : value.longValue();
            return Long.toString(longValue) + "L";
        }
        else if (PsiType.FLOAT.equals(type)) {
            float floatValue = negated ? -value.floatValue() : value.floatValue();
            return Float.toString(floatValue) + 'f';
        }
        else if (PsiType.DOUBLE.equals(type)) {
            double doubleValue = negated ? -value.doubleValue() : value.doubleValue();
            return Double.toString(doubleValue);
        }

        return null;
    }
}
