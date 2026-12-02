package com.agriledger.employee;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;

public interface EmployeeRepository extends Repository<Employee, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Employee> findByIdAndFarmId(long id, long farmId);

    default void lock(long employee, long farm) {
        findByIdAndFarmId(employee,farm).orElseThrow(() -> com.agriledger.common.DomainError.missing("Employee not found."));
    }
}
