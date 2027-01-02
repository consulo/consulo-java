/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package com.intellij.java.impl.ipp.forloop;

import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.PsiExpression;
import com.intellij.java.language.psi.PsiForeachStatement;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.PsiTypeCastExpression;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * User: anna
 * Date: 8/1/12
 */
@ExtensionImpl
public class ReplaceForEachLoopWithOptimizedIndexedForLoopIntention extends ReplaceForEachLoopWithIndexedForLoopIntention {
    @Override
    public String getId() {
        return "java.ReplaceForEachLoopWithOptimizedIndexedForLoopIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.replaceForEachLoopWithOptimizedIndexedForLoopDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.replaceForEachLoopWithOptimizedIndexedForLoopBefore(),
            JavaIntentionLocalize.replaceForEachLoopWithOptimizedIndexedForLoopAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.replaceForEachLoopWithOptimizedIndexedForLoopIntentionName();
    }

    @Override
    protected void createForLoopDeclaration(PsiForeachStatement statement,
                                            PsiExpression iteratedValue,
                                            boolean isArray,
                                            String iteratedValueText,
                                            StringBuilder newStatement, String indexText) {

        String lengthText;
        if (isArray) {
            lengthText = createVariableName(iteratedValueText + "Length", PsiType.INT, statement);
        }
        else {
            lengthText = createVariableName(iteratedValueText + "Size", PsiType.INT, statement);
        }

        newStatement.append("for(int ");
        newStatement.append(indexText);
        newStatement.append(" = 0, ");
        newStatement.append(lengthText);
        newStatement.append(" = ");
        if (iteratedValue instanceof PsiTypeCastExpression) {
            newStatement.append('(');
            newStatement.append(iteratedValueText);
            newStatement.append(')');
        }
        else {
            newStatement.append(iteratedValueText);
        }
        if (isArray) {
            newStatement.append(".length;");
        }
        else {
            newStatement.append(".size();");
        }
        newStatement.append(indexText);
        newStatement.append('<');
        newStatement.append(lengthText);
        newStatement.append(';');
        newStatement.append(indexText);
        newStatement.append("++)");
        newStatement.append("{ ");
    }
}
