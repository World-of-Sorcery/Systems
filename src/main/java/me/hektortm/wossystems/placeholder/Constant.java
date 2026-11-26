package me.hektortm.wossystems.placeholder;

import me.hektortm.wossystems.database.BaseEntity;
import me.hektortm.wossystems.database.annotation.Column;
import me.hektortm.wossystems.database.annotation.Table;

@Table("constants")
public class Constant extends BaseEntity {

    @Column(notNull = true)
    private final String value;

    public Constant(String id, String value) {
        super(id);
        this.value = value;
    }

    public String getValue() { return value; }
}
