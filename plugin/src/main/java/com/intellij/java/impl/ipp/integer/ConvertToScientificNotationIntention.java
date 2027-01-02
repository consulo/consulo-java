/*
 * Copyright 2000-2010 JetBrains s.r.o.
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

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/**
 * @author Konstantin Bulenkov
 */
@ExtensionImpl
public class ConvertToScientificNotationIntention extends ConvertNumberIntentionBase {
    private static final DecimalFormat FORMAT = new DecimalFormat("0.0#############E00", new DecimalFormatSymbols(Locale.US));

    @Override
    public String getId() {
        return "java.ConvertToScientificNotationIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupNumbers()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.convertToScientificNotationDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.convertToScientificNotationBefore(),
            JavaIntentionLocalize.convertToScientificNotationAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.convertToScientificNotationIntentionName();
    }

    @Override
    protected String convertValue(Number value, PsiType type, boolean negated) {
        double doubleValue = Double.parseDouble(value.toString());  // convert to double w/o adding parasitic digits
        String text = FORMAT.format(negated ? -doubleValue : doubleValue);
        return PsiType.FLOAT.equals(type) ? text + "f" : text;
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ConvertToScientificNotationPredicate();
    }
}
