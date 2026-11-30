package tn.iit.blood.service_don_stock.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tn.iit.blood.service_don_stock.model.Lieu;
import tn.iit.blood.service_don_stock.repository.LieuRepository;

import java.util.Optional;

/**
 * Resolves the place whose stock_niveau rows must be updated for a collection.
 *
 * A mobile collection has no stock of its own: S4-03/S4-07 require it to feed
 * the CRTS of its region.  Permanent places keep using their own stock rows.
 * When no regional CRTS exists the resolution is empty: callers must keep the
 * collection pending rather than declare it against a site with no stock rows.
 */
@Component
public class CentreResolver {

    public static final String TYPE_COLLECTE_MOBILE = "COLLECTE_MOBILE";
    public static final String TYPE_CRTS = "CRTS";

    private static final Logger log = LoggerFactory.getLogger(CentreResolver.class);

    private final LieuRepository lieuRepo;

    public CentreResolver(LieuRepository lieuRepo) {
        this.lieuRepo = lieuRepo;
    }

    /**
     * @return the place whose stock_niveau rows receive the collection: the
     *         centre itself for a permanent place, the CRTS of its region for a
     *         mobile collection. Empty when there is no valid stock destination,
     *         so callers can keep the collection pending instead of dropping it.
     */
    public Optional<Lieu> resolveStockCentre(String centreId) {
        if (centreId == null || centreId.isBlank()) {
            return Optional.empty();
        }
        Optional<Lieu> centre = lieuRepo.findById(centreId);
        if (centre.isEmpty()) {
            log.warn("Collecting centre {} not found; no stock destination", centreId);
            return Optional.empty();
        }
        Lieu lieu = centre.get();
        if (!TYPE_COLLECTE_MOBILE.equals(lieu.getType())) {
            return Optional.of(lieu);
        }
        Optional<Lieu> crts = lieuRepo.findByTypeAndRegion(TYPE_CRTS, lieu.getRegion());
        if (crts.isEmpty()) {
            // A mobile site has no stock rows of its own: using it would declare the
            // donation to CNTS and then silently move no pouch.
            log.warn("No CRTS seeded for region {} (mobile centre {}); "
                    + "not using the mobile site as stock destination",
                    lieu.getRegion(), centreId);
        }
        return crts;
    }

    /**
     * Effective centre id sent to CNTS for a collection.
     *
     * @throws StockDestinationUnavailableException when the collection has no
     *         valid stock destination, so the caller keeps it pending
     */
    public String resolveStockCentreId(String centreId) {
        return resolveStockCentre(centreId)
                .map(Lieu::getId)
                .orElseThrow(() -> new StockDestinationUnavailableException(centreId));
    }
}
