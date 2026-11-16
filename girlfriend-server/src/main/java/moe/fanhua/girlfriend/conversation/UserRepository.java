package moe.fanhua.girlfriend.conversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByChannelAndExternalId(String channel, String externalId);
}
