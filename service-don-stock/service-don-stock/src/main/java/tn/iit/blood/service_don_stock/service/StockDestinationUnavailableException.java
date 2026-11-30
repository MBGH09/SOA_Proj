package tn.iit.blood.service_don_stock.service;

/**
 * Raised when a collection has no valid stock destination.
 *
 * A mobile collection must feed the CRTS of its region: the mobile site itself
 * has no stock_niveau rows, so declaring the donation against it would lose
 * the pouches. Callers must keep the donation pending instead of silently
 * writing nowhere.
 */
public class StockDestinationUnavailableException extends RuntimeException {

    public StockDestinationUnavailableException(String centreId) {
        super("no CRTS configured for the region of collecting centre " + centreId);
    }
}
