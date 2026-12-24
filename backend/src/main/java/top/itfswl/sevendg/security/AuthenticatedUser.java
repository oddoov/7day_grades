package top.itfswl.sevendg.security;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import top.itfswl.sevendg.entity.UserEntity;
import top.itfswl.sevendg.enums.FeaturePermission;

import java.util.Collection;
import java.util.List;

@Getter
public class AuthenticatedUser implements UserDetails {

    private final Long id;
    private final String username;
    private final String password;
    private final boolean enabled;
    private final List<GrantedAuthority> authorities;

    public AuthenticatedUser(UserEntity user) {
        this.id = user.getId();
        this.username = user.getUsername();
        this.password = user.getPasswordHash();
        this.enabled = user.isEnabled();
        this.authorities = java.util.stream.Stream.concat(
                        java.util.stream.Stream.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_" + user.getRoleType().name())),
                        FeaturePermission.effectiveCodes(user.getRoleType(), user.getFeaturePermissions()).stream()
                                .map(permission -> new SimpleGrantedAuthority("FEATURE_" + permission))
                )
                .toList();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
