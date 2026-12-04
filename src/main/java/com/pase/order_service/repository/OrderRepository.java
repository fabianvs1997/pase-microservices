package com.pase.order_service.repository;

import com.pase.order_service.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Acceso a datos de la entidad {@link Order} mediante Spring Data JPA. Los filtros del listado se construyen
 * con {@link OrderSpecifications}.
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {
}
