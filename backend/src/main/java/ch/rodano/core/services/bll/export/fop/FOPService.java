package ch.rodano.core.services.bll.export.fop;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;

import org.w3c.dom.Document;

public interface FOPService {
	/**
	 * Transform an XML document with an XSL stylesheet and render the result as PDF.
	 * @param out the destination PDF stream
	 * @param doc the source XML document
	 * @param xsl the stylesheet stream
	 * @param parameters the stylesheet parameters
	 */
	void writePDF(final OutputStream out, final Document doc, final InputStream xsl, final Map<String, String> parameters);

}
