package use;
import arr.*;
@Ent(foreignKeys = {@Fk(parent = String.class, parentColumns = {"id"}, childColumns = {"sid"}, onDelete = 3)}, indices = {})
public class C { }
