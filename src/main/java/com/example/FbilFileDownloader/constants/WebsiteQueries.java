package com.example.FbilFileDownloader.constants;

public class WebsiteQueries {
    public static final String LOCATION_AND_FILE_NAMES =  "with base as (\n" +
            "\tselect tmpc.key_name, tmpc.key_value, tmpc.process_id from \n" +
            "\ttb_mst_process_config tmpc, tb_mst_process tmp, tb_mst_products tmps \n" +
            "\twhere tmpc.process_id = tmp.process_id \n" +
            "\tand tmps.product_id = tmp.product_id \n" +
            "\tand tmpc.key_name in ('benchmark_file_name', 'base_data_location') \n" +
            "\tand tmps.long_name =:longName  \n" +
            ")\n" +
            "select \n" +
            "\tmax(case when key_name='benchmark_file_name' then key_value end) as file_name,\n" +
            "\tmax(case when key_name='base_data_location' then key_value end) as file_location\n" +
            "from base\n" +
            "group by process_id";
}
