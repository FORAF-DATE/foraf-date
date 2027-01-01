package org.foraf.cord.adapter.pdf;

import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.OrderType;
import org.foraf.cord.usecase.port.OrderDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class OpenPdfOrderDocument implements OrderDocument {

    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD);
    private static final Font LABEL = new Font(Font.HELVETICA, 11, Font.BOLD);
    private static final Font TEXT = new Font(Font.HELVETICA, 11);

    private final String verifyBaseUrl;
    private final ZoneId zone;

    OpenPdfOrderDocument(@Value("${cord.verify-base-url}") String verifyBaseUrl,
                         @Value("${cord.zone}") String zone) {
        this.verifyBaseUrl = verifyBaseUrl.replaceAll("/+$", "");
        this.zone = ZoneId.of(zone);
    }

    @Override
    public byte[] draw(ClinicalOrder order) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter.getInstance(document, bytes);
        document.open();
        boolean exam = order.type() == OrderType.EXAM;
        document.add(new Paragraph("FORAF Foundation", TITLE));
        document.add(new Paragraph(exam ? "External exam order" : "Referral", TITLE));
        line(document, "Date",
                DateTimeFormatter.ofPattern("yyyy-MM-dd").format(order.createdAt().atZone(zone)));
        line(document, "Patient", order.patientName());
        line(document, "Ophthalmologist", order.specialistName());
        if (exam) {
            line(document, "Exam", order.examCode().label());
        }
        line(document, "Indication", order.description());
        String check = verifyBaseUrl + "/" + order.verificationCode();
        Image code = qr(check);
        code.setSpacingBefore(24);
        document.add(code);
        document.add(new Paragraph("Check that this order is authentic: " + check, TEXT));
        document.close();
        return bytes.toByteArray();
    }

    /** One grey byte per point, so no graphics system is needed. */
    private static Image qr(String text) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 140, 140);
            byte[] pixels = new byte[matrix.getWidth() * matrix.getHeight()];
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    pixels[y * matrix.getWidth() + x] = (byte) (matrix.get(x, y) ? 0 : 255);
                }
            }
            return Image.getInstance(matrix.getWidth(), matrix.getHeight(), 1, 8, pixels);
        } catch (WriterException impossible) {
            throw new IllegalStateException("The QR code cannot be drawn", impossible);
        }
    }

    private static void line(Document document, String label, String value) {
        document.add(new Paragraph(label, LABEL));
        document.add(new Paragraph(value, TEXT));
    }
}
