package com.nvhuong.devworkbench.plugin.xwiki;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xwiki.xml.html.HTMLCleaner;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;

/** Reads rendered XHTML into a DOM, for the viewer and for the Markdown conversion. */
final class XWikiXml {

    private XWikiXml() {
    }

    /** Parses the markup as XML; markup that is not well formed is repaired with the XWiki HTML cleaner. */
    static Document parse(String xhtml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xhtml)));
        } catch (Exception malformed) {
            try {
                HTMLCleaner cleaner = XWikiRendering.components().getInstance(HTMLCleaner.class);
                return cleaner.clean(new StringReader(xhtml));
            } catch (Exception failure) {
                throw new IllegalStateException("cannot read the rendered page: " + malformed.getMessage(), failure);
            }
        }
    }
}
