/*
 * Copyright 2003-2006 Dave Griffith, Bas Leijdekkers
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
package com.intellij.java.impl.ipp.comment;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiElementFactory;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiParserFacade;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.List;

@ExtensionImpl
public class ChangeToEndOfLineCommentIntention extends Intention {
    @Override
    public String getId() {
        return "java.ChangeToEndOfLineCommentIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupComments()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.changeToEndOfLineCommentDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.changeToEndOfLineCommentBefore(),
            JavaIntentionLocalize.changeToEndOfLineCommentAfter()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.changeToEndOfLineCommentIntentionName();
    }

    protected PsiElementPredicate getElementPredicate() {
        return new CStyleCommentPredicate();
    }

    public void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiComment comment = (PsiComment) element;
        Project project = comment.getProject();
        CodeStyleManager codeStyleManager = CodeStyleManager.getInstance(project);
        PsiElement parent = comment.getParent();
        assert parent != null;
        PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
        String commentText = comment.getText();
        PsiElement whitespace = comment.getNextSibling();
        String text = commentText.substring(2, commentText.length() - 2);
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 1; i--) {
            PsiComment nextComment =
                factory.createCommentFromText("//" + lines[i].trim(),
                    parent);
            parent.addAfter(nextComment, comment);
            if (whitespace != null) {
                PsiParserFacade parserFacade = PsiParserFacade.SERVICE.getInstance(project);
                PsiElement newWhiteSpace =
                    parserFacade.createWhiteSpaceFromText(whitespace.getText());
                parent.addAfter(newWhiteSpace, comment);
            }
        }
        PsiComment newComment =
            factory.createCommentFromText("//" + lines[0], parent);
        PsiElement replacedComment = comment.replace(newComment);
        codeStyleManager.reformat(replacedComment);
    }
}