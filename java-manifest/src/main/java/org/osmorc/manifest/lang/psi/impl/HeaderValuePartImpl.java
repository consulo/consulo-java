/*
 * Copyright (c) 2007-2009, Osmorc Development Team
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification,
 * are permitted provided that the following conditions are met:
 *     * Redistributions of source code must retain the above copyright notice, this list
 *       of conditions and the following disclaimer.
 *     * Redistributions in binary form must reproduce the above copyright notice, this
 *       list of conditions and the following disclaimer in the documentation and/or other
 *       materials provided with the distribution.
 *     * Neither the name of 'Osmorc Development Team' nor the names of its contributors may be
 *       used to endorse or promote products derived from this software without specific
 *       prior written permission.
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY
 * EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
 * MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL
 * THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT
 * OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION)
 * HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR
 * TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE,
 * EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.osmorc.manifest.lang.psi.impl;


import consulo.language.ast.ASTNode;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.language.psi.PsiReference;
import consulo.language.psi.stub.IStubElementType;
import consulo.language.psi.util.PsiTreeUtil;
import org.osmorc.manifest.lang.ManifestFileType;
import org.osmorc.manifest.lang.ManifestTokenType;
import org.osmorc.manifest.lang.headerparser.HeaderParser;
import consulo.java.manifest.lang.headerparser.HeaderUtil;
import org.osmorc.manifest.lang.psi.Clause;
import org.osmorc.manifest.lang.psi.HeaderValuePart;
import org.osmorc.manifest.lang.psi.ManifestToken;
import org.osmorc.manifest.lang.psi.stub.HeaderValuePartStub;

/**
 * @author Robert F. Beeger (robert@beeger.net)
 */
public class HeaderValuePartImpl extends ManifestElementBase<HeaderValuePartStub> implements HeaderValuePart {
  public HeaderValuePartImpl(HeaderValuePartStub stub, IStubElementType nodeType) {
    super(stub, nodeType);
  }

  public HeaderValuePartImpl(ASTNode node) {
    super(node);
  }


  public String getUnwrappedText() {
    String result;
    HeaderValuePartStub stub = getStub();
    if (stub != null) {
      result = stub.getUnwrappedText();
    }
    else {
      StringBuilder builder = new StringBuilder();
      PsiElement element = getFirstChild();
      while (element != null) {
        boolean ignore = false;
        if (element instanceof ManifestToken) {
          ManifestToken manifestToken = (ManifestToken)element;
          if (manifestToken.getTokenType() == ManifestTokenType.NEWLINE ||
              manifestToken.getTokenType() == ManifestTokenType.SIGNIFICANT_SPACE) {
            ignore = true;
          }
        }
        if (!ignore) {
          builder.append(element.getText());
        }
        element = element.getNextSibling();
      }

      result = builder.toString();
    }
    return result.trim();
  }

  @Override
  public void setText(String text) {
    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
String dummyTemplate;
    if (getText().endsWith("\n")) {
      dummyTemplate = "Dummy: %s\n";
    }
    else {
      dummyTemplate = "Dummy: %s";
    }

    PsiFile fromText = PsiFileFactory.getInstance(getProject())
      .createFileFromText("DUMMY.MF", ManifestFileType.INSTANCE, String.format(dummyTemplate, text));


    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Clause clause = PsiTreeUtil.findChildOfAnyType(fromText, Clause.class);
    if(clause == null) {
      return;
    }

    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
HeaderValuePart value = clause.getValue();
    if (value != null) {
      replace(value);
    }
  }

  public Object getConvertedValue() {
    HeaderParser headerParser = HeaderUtil.getHeaderParser(this);
    if (headerParser != null) {
      return headerParser.getValue(this);
    }
    return null;
  }

  @Override
  public PsiReference[] getReferences() {
    HeaderParser headerParser = HeaderUtil.getHeaderParser(this);
    if (headerParser != null) {
      return headerParser.getReferences(this);
    }
    return PsiReference.EMPTY_ARRAY;
  }
}
