package repository;

import model.Address;

import java.util.List;

/** Data access for the {@code addresses} table. */
public interface AddressRepository extends CrudRepository<Address> {

    List<Address> findByCustomerId(long customerId);

    /** Deletes all addresses of a customer. Returns rows affected. */
    int deleteByCustomerId(long customerId);
}
