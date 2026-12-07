package org.cryptoqr.android;

import org.cryptoqr.core.CqrFrames;
import org.cryptoqr.core.PrintGrid;

import android.content.Context;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PdfExportTest {
    @Test public void everyPageIncludesAProjectLinkInsideTheFooter() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        byte[] archive = new byte[5 * CqrFrames.SHARD_BYTES];
        System.arraycopy(new byte[]{'C', 'Q', 'R', '2'}, 0, archive, 0, 4);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        DemoPdfWriter.writeEncrypted(context, archive, PrintGrid.TWO_BY_TWO, 0, output);
        try (PDDocument pdf = PDDocument.load(output.toByteArray())) {
            assertEquals(2, pdf.getNumberOfPages());
            for (PDPage page : pdf.getPages()) {
                assertEquals(1, page.getAnnotations().size());
                PDAnnotationLink link = (PDAnnotationLink) page.getAnnotations().get(0);
                assertEquals("https://github.com/g3orgs/CryptoCR", ((PDActionURI) link.getAction()).getURI());
                PDRectangle area = link.getRectangle();
                assertTrue(area.getWidth() > 80 && area.getHeight() >= 10);
                assertTrue(area.getLowerLeftX() >= PrintGrid.PAGE_WIDTH / 2f);
                assertTrue(area.getUpperRightX() <= page.getMediaBox().getWidth());
                assertTrue(area.getLowerLeftY() > 0 && area.getUpperRightY() < 45);
            }
        }
    }
}
