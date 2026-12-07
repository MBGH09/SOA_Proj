package tn.iit.blood.service_don_stock.soap;

/**
 * Thrown when the CNTS SOAP service rejects the request itself (unknown blood
 * group or component, invalid quantity). A SOAP Client fault is a business
 * validation answer: it is never retried and is mapped to gRPC
 * {@code INVALID_ARGUMENT} in {@code DonStockGrpcService} (R10).
 */
public class DemandeInvalideException extends RuntimeException {

    public DemandeInvalideException(String message) {
        super(message);
    }
}
