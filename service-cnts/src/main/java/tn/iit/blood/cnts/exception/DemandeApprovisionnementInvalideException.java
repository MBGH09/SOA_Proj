package tn.iit.blood.cnts.exception;

import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;

/**
 * Thrown when an approvisionnement request carries an unknown blood group or
 * component, or an invalid quantity (R10/R11).
 *
 * <p>It is a SOAP <em>Client</em> fault: the request is invalid, so it must
 * never be reported as {@link StockCentralInsuffisantException} (a shortage
 * would open a public appeal for data that is simply wrong).</p>
 */
@SoapFault(faultCode = FaultCode.CLIENT, faultStringOrReason = "Demande d'approvisionnement invalide")
public class DemandeApprovisionnementInvalideException extends RuntimeException {

    public DemandeApprovisionnementInvalideException(String message) {
        super(message);
    }
}
