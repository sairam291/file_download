package com.example.FbilFileDownloader;

public final class Contants {

    public static final String LOCATION_AND_FILE_NAMES_QUERY =
            "with loc as ( " +
                    " select process_id, key_name, key_value from tb_mst_process_config where process_id in ( " +
                    "     select process_id from tb_mst_process where product_id in ( " +
                    "         select product_id from tb_mst_products where long_name = :longName " +
                    "     ) " +
                    " ) and key_name = 'base_data_location' " +
                    "), " +
                    "fname as ( " +
                    " select process_id, key_name, key_value from tb_mst_process_config where process_id in ( " +
                    "     select process_id from tb_mst_process where product_id in ( " +
                    "         select product_id from tb_mst_products where long_name = :longName " +
                    "     ) " +
                    " ) and key_name = 'benchmark_file_name' " +
                    ") " +
                    "select fname.key_value as file_name, loc.key_value as file_location " +
                    "from fname, loc where fname.process_id = loc.process_id";

    private Contants() {
    }
}
