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
package com.intellij.java.impl.ipp.enumswitch;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;

import java.util.ArrayList;
import java.util.List;

@ExtensionImpl
public class CreateEnumSwitchBranchesIntention extends Intention {
    @Override
    public String getId() {
        return "java.CreateEnumSwitchBranchesIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.createEnumSwitchBranchesDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.createEnumSwitchBranchesBefore(),
            JavaIntentionLocalize.createEnumSwitchBranchesAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.createEnumSwitchBranchesIntentionName();
    }

    protected PsiElementPredicate getElementPredicate() {
        return new EnumSwitchPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        if (element instanceof PsiWhiteSpace) {
            element = element.getPrevSibling();
        }
        PsiSwitchStatement switchStatement = (PsiSwitchStatement) element;
        PsiCodeBlock body = switchStatement.getBody();
        PsiExpression switchExpression = switchStatement.getExpression();
        if (switchExpression == null) {
            return;
        }
        PsiClassType switchType =
            (PsiClassType) switchExpression.getType();
        if (switchType == null) {
            return;
        }
        PsiClass enumClass = switchType.resolve();
        if (enumClass == null) {
            return;
        }
        PsiField[] fields = enumClass.getFields();
        List<String> missingEnumElements =
            new ArrayList<String>(fields.length);
        for (PsiField field : fields) {
            if (field instanceof PsiEnumConstant) {
                missingEnumElements.add(field.getName());
            }
        }
        if (body != null) {
            PsiStatement[] statements = body.getStatements();
            for (PsiStatement statement : statements) {
                if (!(statement instanceof PsiSwitchLabelStatement)) {
                    continue;
                }
                PsiSwitchLabelStatement labelStatement =
                    (PsiSwitchLabelStatement) statement;
                PsiExpression value = labelStatement.getCaseValue();
                if (!(value instanceof PsiReferenceExpression)) {
                    continue;
                }
                PsiReferenceExpression reference =
                    (PsiReferenceExpression) value;
                PsiElement resolved = reference.resolve();
                if (!(resolved instanceof PsiEnumConstant)) {
                    continue;
                }
                PsiEnumConstant enumConstant = (PsiEnumConstant) resolved;
                missingEnumElements.remove(enumConstant.getName());
            }
        }
        StringBuilder buffer = new StringBuilder();
        buffer.append("switch(");
        buffer.append(switchExpression.getText());
        buffer.append("){");
        if (body != null) {
            PsiElement[] children = body.getChildren();
            for (int i = 1; i < children.length - 1; i++) {
                buffer.append(children[i].getText());
            }
        }
        for (String missingEnumElement : missingEnumElements) {
            buffer.append("case ");
            buffer.append(missingEnumElement);
            buffer.append(": break;");
        }
        buffer.append('}');
        String newStatement = buffer.toString();
        replaceStatement(newStatement, switchStatement);
    }
}